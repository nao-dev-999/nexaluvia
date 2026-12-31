import test from "node:test";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { once } from "node:events";
import { setTimeout as sleep } from "node:timers/promises";
import { createClient } from "redis";
import { KEYS, MAINTENANCE_KEY } from "../src/admission/redis-store.ts";

test("built Next.js proxy: 503 notice, secure cookie, retry, excluded health, mutation and fail-open",
  { skip: process.env.NEXALUVIA_TEST_REDIS !== "true", timeout: 30_000 }, async () => {
    const url = "redis://127.0.0.1:6379/14";
    const redis = createClient({ url, socket: { reconnectStrategy: false } });
    redis.on("error", () => {});
    await redis.connect();
    await redis.del([...Object.values(KEYS), MAINTENANCE_KEY]);
    await redis.hSet(KEYS.settings, { limit: 1, windowSeconds: 300 });
    const port = 31319;
    const origin = "http://127.0.0.1:" + port;
    const server = spawn(process.execPath, ["node_modules/next/dist/bin/next", "start", "-H", "127.0.0.1", "-p", String(port)], {
      env: { ...process.env, ADMISSION_REDIS_URL: url, NEXALUVIA_SCREEN_MAINTENANCE_ENABLED: "true", NEXT_TELEMETRY_DISABLED: "1" },
      stdio: ["ignore", "pipe", "pipe"],
    });
    let logs = "";
    server.stdout?.on("data", data => { logs += data.toString(); });
    server.stderr?.on("data", data => { logs += data.toString(); });
    const exited = once(server, "exit");
    try {
      let ready = false;
      for (let i = 0; i < 60; i++) {
        if (server.exitCode !== null) break;
        try {
          if ((await fetch(origin + "/health")).ok) { ready = true; break; }
        } catch {}
        await sleep(200);
      }
      assert.ok(ready, logs);
      assert.equal(await redis.zCard(KEYS.active), 0);
      await redis.set(MAINTENANCE_KEY, "1");
      const maintenance = await fetch(origin + "/", { headers: { accept: "text/html" } });
      assert.equal(maintenance.status, 503);
      assert.match(await maintenance.text(), /メンテナンス中/);
      const mutation = await fetch(origin + "/cart", { method: "POST", headers: { accept: "text/html" } });
      assert.equal(mutation.status, 503);
      assert.match((await mutation.json()).message, /メンテナンス中/);
      assert.equal((await fetch(origin + "/health")).status, 200);
      assert.equal(await redis.zCard(KEYS.active), 0);
      await redis.set(MAINTENANCE_KEY, "0");
      const first = await fetch(origin + "/", { headers: { accept: "text/html" } });
      assert.equal(first.status, 200);
      const firstCookie = first.headers.get("set-cookie")!;
      assert.match(firstCookie, /visitId=[A-Za-z0-9_-]{43}/);
      for (const flag of [/HttpOnly/i, /Secure/i, /SameSite=lax/i, /Path=\//i]) assert.match(firstCookie, flag);
      const cookie = firstCookie.split(";")[0];
      const blocked = await fetch(origin + "/?q=original", { headers: { accept: "text/html" } });
      assert.equal(blocked.status, 503);
      assert.equal(blocked.headers.get("retry-after"), "30");
      assert.match(blocked.headers.get("cache-control")!, /no-store/);
      assert.match(await blocked.text(), /http-equiv="refresh" content="30"/);
      const waitingCookie = blocked.headers.get("set-cookie")!.split(";")[0];
      assert.equal(await redis.zCard(KEYS.active), 1);
      assert.equal((await fetch(origin + "/", { headers: { cookie, accept: "text/html" } })).status, 200);
      const notReplay = await fetch(origin + "/cart", { method: "POST", headers: { cookie: waitingCookie, accept: "text/html" } });
      assert.equal(notReplay.status, 503);
      assert.equal((await notReplay.json()).retryAfterSeconds, 30);
      assert.equal((await fetch(origin + "/health")).status, 200);
      await redis.zRem(KEYS.active, cookie.split("=")[1]);
      assert.equal((await fetch(origin + "/?q=original", { headers: { cookie: waitingCookie, accept: "text/html" } })).status, 200);
      await redis.del(KEYS.settings); // A Redis configuration failure follows the same fail-open boundary.
      assert.equal((await fetch(origin + "/", { headers: { accept: "text/html" } })).status, 200);
      assert.equal((logs.match(/"metric":"AdmissionControlStartedCount","value":1/g) ?? []).length, 1);
      assert.match(logs, /admission_control_unavailable/);
    } finally {
      server.kill();
      await exited;
      await redis.del([...Object.values(KEYS), MAINTENANCE_KEY]);
      await redis.close();
    }
  });
