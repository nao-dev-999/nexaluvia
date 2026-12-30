import { createClient } from "redis";
import { isVisitId, type AdmissionDecision, type AdmissionStore, type Protection } from "./gate.ts";

// A common hash tag keeps all Lua keys in the same Redis Cluster slot.
export const KEYS = {
  settings: "shop:{admission}:settings",
  active: "shop:{admission}:active",
  cart: "shop:{admission}:cart",
  checkout: "shop:{admission}:checkout",
  blocked: "shop:{admission}:blocked",
} as const;

// Use Redis server TIME so all Fargate tasks share one time source.
// No limit is hard-coded: operators must populate a positive limit after load testing.
// Rejection never registers a new visitor. Protected/previously admitted visits may exceed the limit.
export const ENTER = `
local limit = tonumber(redis.call('HGET', KEYS[1], 'limit'))
local configuredWindow = redis.call('HGET', KEYS[1], 'windowSeconds')
local window = configuredWindow and tonumber(configuredWindow) or 300
if not limit or limit < 1 or limit ~= math.floor(limit) or limit > 9007199254740991
    or not window or window < 1 or window ~= math.floor(window) or window > 2147483647
    or (configuredWindow and not tonumber(configuredWindow)) then
    return redis.error_reply('invalid admission configuration')
end
local t = redis.call('TIME')
local now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
local cutoff = now - window * 1000
redis.call('ZREMRANGEBYSCORE', KEYS[2], '-inf', '(' .. string.format('%.0f', cutoff))
redis.call('ZREMRANGEBYSCORE', KEYS[3], '-inf', now)
redis.call('ZREMRANGEBYSCORE', KEYS[4], '-inf', now)
local count = redis.call('ZCARD', KEYS[2])
if count < limit then redis.call('DEL', KEYS[5]) end
local known = redis.call('ZSCORE', KEYS[2], ARGV[1])
local cart = redis.call('ZSCORE', KEYS[3], ARGV[1])
local checkout = redis.call('ZSCORE', KEYS[4], ARGV[1])
if known or cart or checkout or count < limit then
    redis.call('ZADD', KEYS[2], now, ARGV[1])
    return {1, redis.call('ZCARD', KEYS[2]), 0}
end
local began = redis.call('SET', KEYS[5], '1', 'NX')
return {0, count, began and 1 or 0}
`;

const PROTECT = `
local ttl = tonumber(ARGV[2])
if ttl == 0 then
    redis.call('ZREM', KEYS[1], ARGV[1])
else
    local t = redis.call('TIME')
    local now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
    redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now)
    redis.call('ZADD', KEYS[1], now + ttl * 1000, ARGV[1])
end
return 1
`;

function createAdmissionClient(url: string) {
  return createClient({
    url, disableOfflineQueue: true,
    socket: { connectTimeout: 1000, reconnectStrategy: false },
  });
}
type RedisClient = ReturnType<typeof createAdmissionClient>;

export class RedisAdmissionStore implements AdmissionStore {
  private readonly client: RedisClient;
  constructor(client: RedisClient) { this.client = client; }

  async enter(visitId: string): Promise<AdmissionDecision> {
    if (!isVisitId(visitId)) throw new TypeError("Invalid visit ID");
    const result: unknown = await this.client.withCommandOptions({
      timeout: 1000, rejectInFlight: true,
    }).eval(ENTER, {
      keys: [KEYS.settings, KEYS.active, KEYS.cart, KEYS.checkout, KEYS.blocked],
      arguments: [visitId],
    });
    if (!Array.isArray(result) || result.length !== 3
        || ![0, 1].includes(result[0]) || !Number.isSafeInteger(result[1]) || result[1] < 0
        || ![0, 1].includes(result[2])) {
      throw new Error("Invalid admission result");
    }
    return { admitted: result[0] === 1, count: result[1], started: result[2] === 1 };
  }

  async protect(visitId: string, kind: Protection, remainingSeconds: number): Promise<void> {
    if (!isVisitId(visitId) || !["cart", "checkout"].includes(kind)
        || !Number.isSafeInteger(remainingSeconds) || remainingSeconds < 0
        || remainingSeconds > 2147483647) throw new TypeError("Invalid protection");
    await this.client.withCommandOptions({ timeout: 1000, rejectInFlight: true }).eval(PROTECT, {
      keys: [KEYS[kind]], arguments: [visitId, String(remainingSeconds)],
    });
  }
}

let client: RedisClient | undefined;
let connecting: Promise<RedisClient> | undefined;

async function connection(): Promise<RedisClient> {
  if (client?.isReady) return client;
  if (connecting) return connecting;
  const url = process.env.ADMISSION_REDIS_URL;
  if (!url || (process.env.NEXALUVIA_ENV && !url.startsWith("rediss://"))) {
    throw new Error("Admission Redis unavailable");
  }
  // For deployed ElastiCache use rediss:// and credentials injected as a secret.
  const candidate = createAdmissionClient(url);
  // Errors surface via the rejected command; never log the raw Redis error.
  candidate.on("error", () => {});
  const pending = candidate.connect().then(() => {
    client = candidate;
    return candidate;
  }).finally(() => { connecting = undefined; });
  connecting = pending;
  return pending;
}

// Lazy connection: no real Redis or secret needed at build time.
export const admissionStore: AdmissionStore = {
  async enter(id) { return new RedisAdmissionStore(await connection()).enter(id); },
  async protect(id, kind, seconds) {
    return new RedisAdmissionStore(await connection()).protect(id, kind, seconds);
  },
};

export const MAINTENANCE_KEY = "ec:maintenance:enabled";

/** Independent of the admission limit. Redis failure does not stop the shop. */
export async function isScreenMaintenanceEnabled(): Promise<boolean> {
  if (process.env.NEXALUVIA_SCREEN_MAINTENANCE_ENABLED !== "true") return false;
  try {
    const redis = await connection();
    return await redis.withCommandOptions({ timeout: 1000, rejectInFlight: true }).get(MAINTENANCE_KEY) === "1";
  } catch {
    console.warn(JSON.stringify({ logType: "app", level: "WARN", event: "screen_maintenance_flag_unavailable" }));
    return false;
  }
}
