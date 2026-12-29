import test from "node:test";
import assert from "node:assert/strict";
import { createClient } from "redis";
import { KEYS, RedisAdmissionStore } from "../src/admission/redis-store.ts";
import { newVisitId } from "../src/admission/gate.ts";

// The test is opt-in and hard-wired to a disposable localhost database.
test("real Redis: atomic limit, dynamic setting, expiry, protected visits and transition notification",
  { skip: process.env.NEXALUVIA_TEST_REDIS !== "true" }, async () => {
    const client = createClient({ url: "redis://127.0.0.1:6379/15", socket: { reconnectStrategy: false } });
    client.on("error", () => {});
    await client.connect();
    const other = createClient({ url: "redis://127.0.0.1:6379/15", socket: { reconnectStrategy: false } });
    other.on("error", () => {});
    await other.connect();
    try {
      await client.del(Object.values(KEYS));
      const store = new RedisAdmissionStore(client);
      const second = new RedisAdmissionStore(other);
      await assert.rejects(store.enter(newVisitId())); // Missing limit never silently becomes a fixed limit.
      await client.hSet(KEYS.settings, { limit: 2, windowSeconds: 300 });
      const ids = Array.from({ length: 20 }, newVisitId);
      const decisions = await Promise.all(ids.map((id, i) => (i % 2 ? store : second).enter(id)));
      assert.equal(decisions.filter(d => d.admitted).length, 2);
      assert.equal(decisions.filter(d => d.started).length, 1);
      assert.equal(await client.zCard(KEYS.active), 2);
      const known = ids[decisions.findIndex(d => d.admitted)];
      assert.equal((await second.enter(known)).admitted, true);
      const cart = newVisitId(), checkout = newVisitId();
      await store.protect(cart, "cart", 3600);
      await store.protect(checkout, "checkout", 3600);
      assert.equal((await second.enter(cart)).admitted, true);
      assert.equal((await second.enter(checkout)).admitted, true);
      assert.equal(await client.zCard(KEYS.active), 4);
      await store.protect(cart, "cart", 0);
      await client.zRem(KEYS.active, cart);
      assert.equal((await second.enter(cart)).admitted, false);
      // The operator can increase the limit without a restart; a later rejection triggers once again.
      await client.hSet(KEYS.settings, "limit", 4);
      assert.equal((await second.enter(cart)).admitted, true);
      assert.equal((await second.enter(newVisitId())).started, true);
      assert.equal((await store.enter(newVisitId())).started, false);
      // Expire all ordinary visits without waiting five minutes.
      for (const id of await client.zRange(KEYS.active, 0, -1)) {
        await client.zAdd(KEYS.active, { score: 1, value: id });
      }
      const reopened = await second.enter(newVisitId());
      assert.equal(reopened.admitted, true);
      assert.equal(reopened.count, 1);
      // Expired protection must not force entry when full.
      await client.hSet(KEYS.settings, "limit", 1);
      await client.zAdd(KEYS.checkout, { score: 1, value: checkout });
      assert.equal((await store.enter(checkout)).admitted, false);
      await client.hSet(KEYS.settings, "windowSeconds", "invalid");
      await assert.rejects(store.enter(newVisitId()));
    } finally {
      await client.del(Object.values(KEYS));
      await Promise.all([client.close(), other.close()]);
    }
  });
