import test from "node:test";
import assert from "node:assert/strict";
import {
  createAttempt,
  normalized,
  restore,
  remember,
  clearAttempt,
  parseAttempt,
  total,
  matches,
  outcome,
  canCheckout,
  ready,
} from "./checkout-model.ts";
import type { View } from "./cart-api";
const subject = crypto.randomUUID();
const cart: View = {
  shopId: crypto.randomUUID(),
  shopName: "Shop",
  version: 4,
  lines: [
    {
      skuId: crypto.randomUUID(),
      productId: crypto.randomUUID(),
      name: null,
      variant: null,
      image: null,
      quantity: 999,
      unitPrice: "999999999999",
      lineSubtotal: "998999999999001",
      priceChanged: false,
      status: "AVAILABLE",
    },
  ],
  subtotal: "998999999999001",
  hasIssues: false,
};
const form = {
  recipientName: "  Nếp ",
  phone: "+84 123",
  address: "  Huế ",
  note: "",
};
test("recipient uses Java trim, NFC and code points before length checks", () => {
  assert.equal(normalized("recipientName", form.recipientName), "Nếp");
  assert.equal(
    normalized("address", "ế".normalize("NFD").repeat(500)),
    "ế".repeat(500),
  );
  assert.equal(normalized("recipientName", "😀".repeat(101)), null);
  assert.equal(normalized("phone", "123\n"), null);
  assert.equal(normalized("address", "\u2003"), null);
  assert.equal(normalized("note", "first\nsecond"), "first\nsecond");
});
test("whole-cart prices stay exact and frozen through ambiguity", () => {
  const input = structuredClone(cart);
  const a = createAttempt(subject, input, form);
  input.lines[0].unitPrice = "0";
  assert.equal(total(a), cart.subtotal);
  assert.equal(total(createAttempt(subject, input, form)), "0");
  for (const status of [400, 401, 403, 409, 500, 504, 0]) {
    const next = outcome(a, status, "unknown");
    assert.equal(next.kind, "UNCERTAIN");
    assert.ok("attempt" in next && next.attempt === a);
  }
  assert.equal(outcome(a, 409, "ORDER_PRICE_CHANGED").kind, "REJECTED");
  assert.equal(outcome(a, 409, "CART_SESSION_CHANGED").kind, "UNCERTAIN");
  const receipt = {
    shopId: a.shop,
    orderId: a.body.orderId,
    total: cart.subtotal,
    currency: "VND",
    status: "PLACED",
    paymentStatus: "UNCOLLECTED",
  };
  assert.ok(matches(a, receipt));
  assert.ok(!matches(a, { ...receipt, orderId: subject }));
});
test("private recovery rejects mismatched, malformed and oversized records", () => {
  const a = createAttempt(subject, cart, form);
  const raw = JSON.stringify(a);
  assert.deepEqual(parseAttempt(raw, subject), a);
  assert.throws(() => parseAttempt(raw, cart.shopId));
  assert.throws(() => parseAttempt(raw.replace("999999999999", "00"), subject));
  assert.throws(() => parseAttempt(" ".repeat(32769) + raw, subject));
  assert.throws(() => parseAttempt(raw.replace('"note"', '"total"'), subject));
  assert.throws(() =>
    parseAttempt(JSON.stringify({ ...a, shop: [a.shop] }), subject),
  );
  const previous = Object.getOwnPropertyDescriptor(
    globalThis,
    "sessionStorage",
  );
  Object.defineProperty(globalThis, "sessionStorage", {
    configurable: true,
    get() {
      throw Error("denied");
    },
  });
  try {
    assert.equal(remember(a), false);
    assert.deepEqual(restore(subject), a);
    assert.equal(restore(null), undefined);
    assert.equal(restore(subject), undefined);
  } finally {
    if (previous) Object.defineProperty(globalThis, "sessionStorage", previous);
    else Reflect.deleteProperty(globalThis, "sessionStorage");
    clearAttempt();
  }
});
test("unavailable lines and missing independent grants block review", () => {
  const session = {
    authenticated: true,
    subject,
    displayName: null,
    csrfToken: "test",
    capabilities: ["cart:read", "customer-order:create", "customer-order:read"],
  };
  assert.ok(canCheckout(session));
  for (const removed of session.capabilities)
    assert.ok(
      !canCheckout({
        ...session,
        capabilities: session.capabilities.filter((p) => p !== removed),
      }),
    );
  assert.ok(!ready({ ...cart, lines: [] }));
  assert.ok(
    !ready({
      ...cart,
      lines: [{ ...cart.lines[0], status: "INSUFFICIENT_STOCK" }],
    }),
  );
});
