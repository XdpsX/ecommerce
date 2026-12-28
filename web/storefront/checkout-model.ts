import type { Session, View } from "./cart-api";
export const limits = {
  recipientName: 100,
  phone: 32,
  address: 500,
  note: 500,
};
export type Field = keyof typeof limits;
export const fields = Object.keys(limits) as Field[];
export type Recipient = Record<Field, string>;
type Item = { skuId: string; quantity: number; expectedUnitPrice: string };
export type Attempt = {
  subject: string;
  shop: string;
  body: Recipient & {
    orderId: string;
    expectedCartVersion: number;
    lines: Item[];
  };
};
export type State =
  | { kind: "EDITING" | "REJECTED" }
  | { kind: "PENDING" | "UNCERTAIN"; attempt: Attempt }
  | { kind: "CONFIRMED"; orderId: string };
const uuid = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/;
export function canCheckout(s: Session) {
  return (
    !!s.subject &&
    ["cart:read", "customer-order:create", "customer-order:read"].every((p) =>
      s.capabilities?.includes(p),
    )
  );
}
export function ready(cart: View) {
  return (
    cart.lines.length > 0 &&
    cart.lines.every((l) => l.status === "AVAILABLE" && l.unitPrice !== null)
  );
}
export function normalized(key: Field, value: string) {
  if (
    /[\u0000\ud800-\udfff]/u.test(value) ||
    (key !== "note" && /\p{Cc}/u.test(value))
  )
    return null;
  // Match Java String.trim, NFC, then Character.isWhitespace (excluding non-breaking spaces).
  const text = value
    .replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, "")
    .normalize("NFC");
  if (
    /^[\x09-\x0d\x1c-\x20\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]*$/u.test(
      text,
    )
  )
    return key === "note" ? "" : null;
  return Array.from(text).length <= limits[key] ? text : null;
}
export function createAttempt(
  subject: string,
  cart: View,
  recipient: Recipient,
): Attempt {
  if (!ready(cart)) throw Error("cart");
  const body = {
    orderId: crypto.randomUUID(),
    expectedCartVersion: cart.version,
    lines: cart.lines.map((l) => ({
      skuId: l.skuId,
      quantity: l.quantity,
      expectedUnitPrice: l.unitPrice!,
    })),
    recipientName: "",
    address: "",
    phone: "",
    note: "",
  };
  for (const field of fields) {
    const value = normalized(field, recipient[field]);
    if (value === null) throw Error(field);
    body[field] = value;
  }
  return { subject, shop: cart.shopId, body };
}
export function total(a: Attempt) {
  return a.body.lines
    .reduce(
      (sum, item) =>
        sum + BigInt(item.expectedUnitPrice) * BigInt(item.quantity),
      0n,
    )
    .toString();
}
export function matches(
  a: Attempt,
  r: {
    shopId: string;
    orderId: string;
    total: string;
    currency: string;
    status: string;
    paymentStatus: string;
  },
) {
  return (
    a.shop === r.shopId &&
    a.body.orderId === r.orderId &&
    total(a) === r.total &&
    r.currency === "VND" &&
    r.status === "PLACED" &&
    r.paymentStatus === "UNCOLLECTED"
  );
}
const key = "nep:checkout";
let memory: Attempt | undefined;
export function clearAttempt() {
  memory = undefined;
  try {
    sessionStorage.removeItem(key);
  } catch {}
}
export function remember(a: Attempt) {
  memory = a;
  try {
    const raw = JSON.stringify(a);
    if (new TextEncoder().encode(raw).length > 32768) return false;
    sessionStorage.setItem(key, raw);
    return true;
  } catch {
    return false;
  }
}
export function parseAttempt(raw: string, subject: string) {
  if (new TextEncoder().encode(raw).length > 32768) throw Error("size");
  const a: Attempt = JSON.parse(raw);
  const b = a.body;
  if (
    Object.keys(a).length !== 3 ||
    a.subject !== subject ||
    !uuid.test(subject) ||
    typeof a.shop !== "string" ||
    !uuid.test(a.shop) ||
    Object.keys(b).length !== 7 ||
    typeof b.orderId !== "string" ||
    !uuid.test(b.orderId) ||
    !Number.isSafeInteger(b.expectedCartVersion) ||
    b.expectedCartVersion < 0 ||
    !Array.isArray(b.lines) ||
    !b.lines.length ||
    b.lines.length > 50 ||
    new Set(b.lines.map((l) => l.skuId)).size !== b.lines.length ||
    b.lines.some(
      (l) =>
        Object.keys(l).length !== 3 ||
        typeof l.skuId !== "string" ||
        !uuid.test(l.skuId) ||
        !Number.isInteger(l.quantity) ||
        l.quantity < 1 ||
        l.quantity > 999 ||
        typeof l.expectedUnitPrice !== "string" ||
        !/^(0|[1-9][0-9]{0,11})$/.test(l.expectedUnitPrice),
    ) ||
    fields.some((k) => typeof b[k] !== "string" || normalized(k, b[k]) !== b[k])
  )
    throw Error("invalid");
  return a;
}
export function restore(subject: string | null) {
  if (!subject) {
    clearAttempt();
    return;
  }
  let raw;
  try {
    raw = sessionStorage.getItem(key);
  } catch {}
  if (raw) {
    try {
      return parseAttempt(raw, subject);
    } catch {
      clearAttempt();
      return;
    }
  }
  if (memory?.subject !== subject) clearAttempt();
  return memory;
}
// Only explicit domain rejections establish that it is safe to start a new command.
const conflicts = new Set([
  "CHECKOUT_ALREADY_PLACED",
  "CART_VERSION_CONFLICT",
  "ORDER_COMMAND_CONFLICT",
  "ORDER_NOT_SELLABLE",
  "ORDER_PRICE_CHANGED",
  "ORDER_INSUFFICIENT_STOCK",
  "ORDER_OPENING_STOCK_UNVERIFIED",
]);
export function outcome(a: Attempt, status: number, code: string): State {
  if (
    (status === 400 && ["BAD_REQUEST", "VALIDATION_FAILED"].includes(code)) ||
    (status === 404 &&
      ["SHOP_NOT_FOUND", "ORDER_SKU_NOT_FOUND"].includes(code)) ||
    (status === 409 && conflicts.has(code))
  )
    return { kind: "REJECTED" };
  return { kind: "UNCERTAIN", attempt: a };
}
