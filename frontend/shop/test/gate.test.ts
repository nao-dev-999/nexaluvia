import test from "node:test";
import assert from "node:assert/strict";
import { admit, COOKIE_OPTIONS, isExcluded, isVisitId, newVisitId, updateProtection, type AdmissionStore } from "../src/admission/gate.ts";
import { createNotice } from "../src/admission/notice.ts";

test("32-byte random visit IDs, canonical base64url, secure cookie", () => {
  const ids = Array.from({ length: 100 }, newVisitId);
  assert.equal(new Set(ids).size, ids.length);
  for (const id of ids) {
    assert.ok(isVisitId(id));
    assert.equal(Buffer.from(id, "base64url").length, 32);
  }
  for (const invalid of ["", "a".repeat(42), "a".repeat(44), "x".repeat(43), "x".repeat(42) + "="]) {
    assert.equal(isVisitId(invalid), false);
  }
  assert.deepEqual(COOKIE_OPTIONS, { path: "/", httpOnly: true, secure: true, sameSite: "lax" });
});

test("only explicitly excluded route prefixes bypass gate", () => {
  for (const path of ["/health", "/_next/static/x.js", "/images/a.png", "/styles/a.css",
    "/admin/products", "/v1/webhooks/payment", "/api/external/inbound"]) assert.ok(isExcluded(path), path);
  for (const path of ["/", "/cart", "/checkout/payment", "/api/cart", "/products/a.png", "/healthcheck", "/administrator"])
    assert.equal(isExcluded(path), false, path);
});

test("logging and fail-open without exposing Redis errors", async () => {
  const events: string[] = [];
  const logger = { started: () => events.push("started"), unavailable: () => events.push("unavailable") };
  const store: AdmissionStore = {
    async enter() { return { admitted: false, count: 1, started: true }; },
    async protect() {},
  };
  assert.equal(await admit(store, newVisitId(), logger), false);
  const failure: AdmissionStore = { ...store, async enter() { throw new Error("sensitive details"); } };
  assert.equal(await admit(failure, newVisitId(), logger), true);
  assert.deepEqual(events, ["started", "unavailable"]);
});

test("protection can be set or cleared only with a valid server-side state", async () => {
  const updates: unknown[] = [];
  const store: AdmissionStore = {
    async enter() { return { admitted: true, count: 1, started: false }; },
    async protect(...args) { updates.push(args); },
  };
  const id = newVisitId();
  await updateProtection(store, id, "cart", 120);
  await updateProtection(store, id, "cart", 0);
  assert.deepEqual(updates, [[id, "cart", 120], [id, "cart", 0]]);
  await assert.rejects(updateProtection(store, "bad", "checkout", 120), TypeError);
  await assert.rejects(updateProtection(store, id, "checkout", -1), TypeError);
});

test("503 document reloads same URL in 30 seconds; mutation never replays", async () => {
  const response = createNotice("GET", "text/html");
  const html = await response.text();
  assert.equal(response.status, 503);
  assert.equal(response.headers.get("retry-after"), "30");
  assert.match(response.headers.get("cache-control")!, /no-store/);
  assert.match(html, /http-equiv="refresh" content="30"/);
  assert.doesNotMatch(html, /<script|https?:\/\//);
  assert.match(html, /ただいま混雑しています/);
  const mutation = createNotice("POST", "text/html");
  assert.equal(mutation.status, 503);
  assert.equal((await mutation.json()).retryAfterSeconds, 30);
  assert.equal(await createNotice("HEAD", "text/html").text(), "");
});

test("maintenance notice is distinct, non-cacheable and does not replay mutations", async () => {
  const document = createNotice("GET", "text/html", true);
  assert.equal(document.status, 503);
  assert.match(document.headers.get("cache-control")!, /no-store/);
  assert.match(await document.text(), /ただいまメンテナンス中です/);
  const mutation = createNotice("POST", "text/html", true);
  assert.equal((await mutation.json()).message, "ただいまメンテナンス中です");
  assert.equal(await createNotice("HEAD", "text/html", true).text(), "");
});
