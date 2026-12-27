import { test } from "node:test";
import assert from "node:assert/strict";
import {
  allowedSize,
  changed,
  documentFor,
  edit,
  freeze,
  observe,
  parseCart,
  payload,
  same,
} from "./cart-model.ts";
const shop = crypto.randomUUID(),
  subject = crypto.randomUUID();
const line = {
  productId: crypto.randomUUID(),
  skuId: crypto.randomUUID(),
  quantity: 1,
  observedUnitPrice: "0",
};
test("absolute edits and duplicate adds preserve scope and limits", () => {
  assert.equal(edit([line], { ...line, quantity: 998 }, true)[0].quantity, 999);
  for (const n of [-1, 0, 1.5, 999])
    assert.throws(() => edit([line], { ...line, quantity: n }, true));
  assert.throws(() => edit([line], { ...line, productId: shop }));
  assert.deepEqual(edit([line], { ...line, quantity: 0 }), []);
  const rows = Array.from({ length: 50 }, () => ({
    ...line,
    skuId: crypto.randomUUID(),
  }));
  assert.throws(() => edit(rows, line));
});
test("frozen identity survives reload, stale confirmations cannot clear a new generation", () => {
  const doc = documentFor(shop, [line]);
  const pending = freeze(doc, subject, 3);
  const reloaded = parseCart(JSON.stringify(pending), shop);
  assert.deepEqual(freeze(reloaded, subject, 9), pending);
  assert.throws(() => freeze(reloaded, shop, 9));
  assert.ok(same(pending, reloaded));
  assert.ok(!same(doc, pending));
  assert.ok(!same(pending, freeze(doc, subject, 3)));
  assert.ok(!same(documentFor(shop, [line]), pending));
  assert.deepEqual(Object.keys(payload(pending.lines)[0]).sort(), [
    "productId",
    "quantity",
    "skuId",
  ]);
});
test("invalid data and byte bounds", () => {
  const doc = documentFor(shop, [line]);
  for (const broken of [
    { schemaVersion: 2 },
    { account: "not-guest-data" },
    { reviewOnly: true },
    { lines: [{ ...line, unitPrice: "5" }] },
    { shopId: subject },
    { lines: [line, line] },
    { lines: [{ ...line, quantity: 0 }] },
    { pendingImport: { subject } },
  ]) {
    assert.throws(() => parseCart(JSON.stringify({ ...doc, ...broken }), shop));
  }
  const block = "ế".repeat(21845);
  assert.ok(allowedSize(Array(4).fill(block)));
  assert.ok(!allowedSize([block + "ế"]));
  assert.ok(!allowedSize(Array(5).fill(block)));
});
test("only deliberate edits move a priced line's observed baseline", () => {
  const next = observe([line], shop, "999999999999")[0];
  assert.ok(changed(next, "999999999999"));
  assert.ok(!changed(next, "0"));
  assert.equal(observe([next], next.skuId, null)[0].observedUnitPrice, "0");
  assert.ok(
    !changed(observe([next], next.skuId, "999999999999")[0], "999999999999"),
  );
});

test("a missing receipt retries only the same frozen import, a bad receipt never clears it", async (t) => {
  const { save, guest, importFrozen } = await import("./cart-api.ts");
  const session = {
    authenticated: true,
    subject,
    displayName: null,
    csrfToken: "test",
  };
  const pending = freeze(documentFor(shop, [line]), subject, 8);
  const importId = pending.pendingImport!.importId;
  save(shop, undefined, pending);
  let writes = 0;
  const fake = t.mock.method(
    globalThis,
    "fetch",
    async (url: string, init: RequestInit) => {
      if (init.method === "GET")
        return Response.json(
          { code: "CART_IMPORT_NOT_FOUND" },
          { status: 404 },
        );
      assert.deepEqual(JSON.parse(String(init.body)), {
        importId,
        expectedVersion: 8,
        lines: payload([line]),
      });
      writes++;
      if (writes === 1) throw Error("lost response");
      return Response.json({
        importId,
        shopId: shop,
        resultingVersion: writes === 2 ? 12 : 9,
      });
    },
  );
  await assert.rejects(
    importFrozen(pending, { ...session, subject: shop }, false),
  );
  assert.equal(fake.mock.callCount(), 0);
  await assert.rejects(importFrozen(pending, session, false));
  await assert.rejects(importFrozen(pending, session, true));
  assert.deepEqual(guest(shop), pending);
  await importFrozen(pending, session, true);
  assert.equal(guest(shop), undefined);
  assert.equal(writes, 3);
});
