export type Line = {
  productId: string;
  skuId: string;
  quantity: number;
  observedUnitPrice?: string;
};
export type GuestCart = {
  schemaVersion: 1;
  generationId: string;
  shopId: string;
  lines: Line[];
  reviewOnly?: boolean;
  pendingImport?: {
    subject: string;
    importId: string;
    expectedVersion: number;
  };
};
const uuid = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/;
const validId = (v: unknown) => typeof v === "string" && uuid.test(v);
export function bytes(text: string) {
  return new TextEncoder().encode(text).byteLength;
}
export function parseCart(text: string, shop: string): GuestCart {
  if (bytes(text) > 65536) throw Error("corrupt");
  const c: GuestCart = JSON.parse(text);
  const p = c.pendingImport;
  const extra = (value: object, allowed: string[]) =>
    Object.keys(value).some((k) => !allowed.includes(k));
  if (
    extra(c, [
      "schemaVersion",
      "shopId",
      "generationId",
      "lines",
      "pendingImport",
      "reviewOnly",
    ]) ||
    c.schemaVersion !== 1 ||
    (c.reviewOnly !== undefined && (c.reviewOnly !== true || !p)) ||
    !validId(shop) ||
    c.shopId !== shop ||
    !validId(c.generationId) ||
    !Array.isArray(c.lines) ||
    !c.lines.length ||
    c.lines.length > 50 ||
    new Set(c.lines.map((l) => l.skuId)).size !== c.lines.length ||
    c.lines.some(
      (l) =>
        extra(l, ["productId", "skuId", "quantity", "observedUnitPrice"]) ||
        !validId(l.productId) ||
        !validId(l.skuId) ||
        !validQuantity(l.quantity) ||
        (l.observedUnitPrice !== undefined &&
          (typeof l.observedUnitPrice !== "string" ||
            !/^\d{1,12}$/.test(l.observedUnitPrice))),
    ) ||
    (p !== undefined &&
      (extra(p, ["subject", "importId", "expectedVersion"]) ||
        !validId(p.subject) ||
        !validId(p.importId) ||
        !Number.isSafeInteger(p.expectedVersion) ||
        p.expectedVersion < 0))
  )
    throw Error("corrupt");
  return c;
}
export function validQuantity(n: number) {
  return Number.isInteger(n) && n >= 1 && n <= 999;
}
export function payload(lines: Line[]) {
  return lines.map(({ skuId, productId, quantity }) => ({
    skuId,
    productId,
    quantity,
  }));
}
export function edit(lines: Line[], item: Line, add = false): Line[] {
  const old = lines.find((l) => l.skuId === item.skuId);
  if (old && old.productId !== item.productId) throw Error("association");
  if (!add && item.quantity === 0) return lines.filter((l) => l !== old);
  const quantity = item.quantity + (add && old ? old.quantity : 0);
  if (
    !validQuantity(item.quantity) ||
    !validQuantity(quantity) ||
    (!old && lines.length >= 50)
  )
    throw Error("limit");
  const updated = { ...old, ...item, quantity };
  return old
    ? lines.map((l) => (l === old ? updated : l))
    : [...lines, updated];
}
export function documentFor(shopId: string, lines: Line[]): GuestCart {
  return { schemaVersion: 1, generationId: crypto.randomUUID(), shopId, lines };
}
export function freeze(
  cart: GuestCart,
  subject: string,
  expectedVersion: number,
): GuestCart {
  if (cart.pendingImport) {
    if (cart.pendingImport.subject !== subject) throw Error("account");
    return cart;
  }
  return {
    ...cart,
    pendingImport: { subject, expectedVersion, importId: crypto.randomUUID() },
  };
}
export function same(a?: GuestCart, b?: GuestCart) {
  return (
    a?.generationId === b?.generationId &&
    a?.pendingImport?.importId === b?.pendingImport?.importId
  );
}
export function observe(lines: Line[], skuId: string, price: string | null) {
  return lines.map((l) =>
    l.skuId === skuId && price !== null
      ? { ...l, observedUnitPrice: price }
      : l,
  );
}
export function changed(line: Line, price: string | null) {
  return (
    line.observedUnitPrice !== undefined &&
    price !== null &&
    BigInt(line.observedUnitPrice) !== BigInt(price)
  );
}
export function allowedSize(values: string[]) {
  return (
    values.every((s) => bytes(s) <= 65536) &&
    values.reduce((sum, s) => sum + bytes(s), 0) <= 262144
  );
}
