import { randomBytes } from "node:crypto";

export const VISIT_COOKIE = "visitId";
export const VISIT_HEADER = "x-nexaluvia-visit-id";
export const RETRY_SECONDS = 30;
export const COOKIE_OPTIONS = {
  path: "/", httpOnly: true, secure: true, sameSite: "lax",
} as const;

export type Protection = "cart" | "checkout";
export type AdmissionDecision = { admitted: boolean; count: number; started: boolean };
export interface AdmissionStore {
  enter(visitId: string): Promise<AdmissionDecision>;
  // The trusted BFF supplies the remaining lifetime of real cart/checkout state.
  // Zero clears the mark; never accept this information directly from a browser.
  protect(visitId: string, kind: Protection, remainingSeconds: number): Promise<void>;
}

export function isVisitId(value: unknown): value is string {
  return typeof value === "string" && /^[A-Za-z0-9_-]{43}$/.test(value)
    && Buffer.from(value, "base64url").toString("base64url") === value;
}

export function newVisitId(): string {
  return randomBytes(32).toString("base64url");
}

const excluded = [
  "/health", "/admin", "/v1/admin", "/api/admin",
  "/webhooks", "/v1/webhooks", "/api/webhooks",
  "/external", "/v1/external", "/api/external",
  "/_next", "/images", "/assets", "/styles",
  "/favicon.ico", "/robots.txt", "/sitemap.xml",
];

export function isExcluded(path: string): boolean {
  return excluded.some(prefix => path === prefix || path.startsWith(prefix + "/"));
}

export interface GateLogger {
  started(): void;
  unavailable(): void;
}

export const gateLogger: GateLogger = {
  started() {
    console.info(JSON.stringify({
      logType: "app", level: "INFO", event: "admission_control_started",
      metric: "AdmissionControlStartedCount", value: 1,
    }));
  },
  unavailable() {
    // Do not log token, Redis address, credentials, request URL, or error message.
    console.warn(JSON.stringify({ level: "WARN", event: "admission_control_unavailable" }));
  },
};

export async function admit(
  store: AdmissionStore,
  visitId: string,
  logger: GateLogger = gateLogger,
): Promise<boolean> {
  if (!isVisitId(visitId)) throw new TypeError("Invalid visit ID");
  let decision: AdmissionDecision;
  try {
    decision = await store.enter(visitId);
  } catch {
    logger.unavailable();
    return true; // Design explicitly permits fail-open for admission only.
  }
  if (decision.started) logger.started();
  return decision.admitted;
}

/** Called after the BFF confirms actual cart or checkout state. */
export async function updateProtection(
  store: AdmissionStore, visitId: string, kind: Protection, remainingSeconds: number,
): Promise<void> {
  if (!isVisitId(visitId) || !["cart", "checkout"].includes(kind)
      || !Number.isSafeInteger(remainingSeconds) || remainingSeconds < 0) {
    throw new TypeError("Invalid admission protection");
  }
  try {
    await store.protect(visitId, kind, remainingSeconds);
  } catch {
    // Never roll back a completed cart/order operation because admission tracking failed.
    gateLogger.unavailable();
  }
}
