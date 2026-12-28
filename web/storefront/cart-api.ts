import {
  allowedSize,
  parseCart,
  payload,
  same,
  type GuestCart,
  type Line,
} from "./cart-model.ts";
export type Session = {
  authenticated: boolean;
  subject: string | null;
  displayName: string | null;
  csrfToken: string;
  capabilities?: string[];
};
export type Fact = {
  productId: string;
  skuId: string;
  quantity: number;
  name: string | null;
  variant: string | null;
  image: string | null;
  unitPrice: string | null;
  lineSubtotal: string | null;
  priceChanged: boolean;
  status: "AVAILABLE" | "INSUFFICIENT_STOCK" | "UNAVAILABLE";
};
export type View = {
  shopId: string;
  shopName: string | null;
  lines: Fact[];
  version: number;
  subtotal: string;
  hasIssues: boolean;
};
export type Summary = {
  shopId: string;
  shopName: string | null;
  lineCount: number;
};
export type Index = { items: Summary[]; hasNext: boolean };
export async function api<T>(
  path: string,
  session?: Session,
  body?: unknown,
  method = body ? "POST" : "GET",
): Promise<T> {
  const headers = new Headers();
  if (body) headers.set("Content-Type", "application/json");
  if (session?.subject) {
    headers.set("X-Storefront-Subject", session.subject);
    if (body) headers.set("X-CSRF-TOKEN", session.csrfToken);
  }
  const r = await fetch("/api/storefront/" + path, {
    method,
    headers,
    body: body ? JSON.stringify(body) : undefined,
    cache: "no-store",
    redirect: "error",
    signal: AbortSignal.timeout(12000),
  });
  if (!r.ok) {
    const data = await r.json().catch(() => null);
    throw Object.assign(Error(data?.code ?? String(r.status)), {
      status: r.status,
      orderId: data?.orderId,
    });
  }
  return r.json();
}
export const pathFor = (shop: string) => "customer/shops/" + shop + "/cart";
export const quote = (shop: string, lines: Line[]) =>
  api<View>("shops/" + shop + "/cart/quote", undefined, {
    lines: payload(lines),
  });
const prefix = "nep:cart:";
const memory = new Map<string, string>();
let temporary = false;
export function storageMode() {
  if (!temporary) {
    try {
      if (!navigator.locks) temporary = true;
      else void localStorage.length;
    } catch {
      temporary = true;
    }
  }
  return temporary;
}
function entries() {
  const all = new Map<string, string>();
  if (storageMode()) return memory;
  for (let i = 0; i < localStorage.length; i++) {
    const k = localStorage.key(i);
    if (k?.startsWith(prefix))
      all.set(k.slice(prefix.length), localStorage.getItem(k)!);
  }
  return all;
}
export function guests() {
  const all = entries();
  const parsed = Array.from(all, ([id, s]) => parseCart(s, id));
  if (!allowedSize([...all.values()])) throw Error("size");
  return parsed;
}
export function guest(shop: string) {
  const text = entries().get(shop);
  return text === undefined ? undefined : parseCart(text, shop);
}
export function lock<T>(work: () => T) {
  return storageMode()
    ? Promise.resolve().then(work)
    : navigator.locks.request(prefix, work);
}
export function save(shop: string, prior?: GuestCart, next?: GuestCart) {
  if (!same(guest(shop), prior)) throw Error("stale");
  if (!next?.lines.length) {
    if (temporary) memory.delete(shop);
    else localStorage.removeItem(prefix + shop);
    return;
  }
  const value = JSON.stringify(next);
  parseCart(value, shop);
  const all = new Map(entries());
  all.set(shop, value);
  if (!allowedSize([...all.values()])) throw Error("size");
  if (temporary) memory.set(shop, value);
  else
    try {
      localStorage.setItem(prefix + shop, value);
    } catch {
      // A persisted generation must never be forked into an untracked import.
      if (prior || next.pendingImport || all.size > 1) throw Error("storage");
      temporary = true;
      memory.set(shop, value);
    }
}
export function resetCorrupt(oversized = false) {
  return lock(() => {
    const all = entries();
    for (const [shop, value] of all) {
      try {
        const doc = parseCart(value, shop);
        if (oversized && !doc.pendingImport) {
          if (temporary) memory.delete(shop);
          else localStorage.removeItem(prefix + shop);
        }
      } catch {
        if (temporary) memory.delete(shop);
        else localStorage.removeItem(prefix + shop);
      }
    }
  });
}
export async function importFrozen(
  cart: GuestCart,
  session: Session,
  resume: boolean,
) {
  const { subject, importId, expectedVersion } = cart.pendingImport!;
  if (cart.reviewOnly || subject !== session.subject) throw Error("account");
  const endpoint = pathFor(cart.shopId) + "/imports";
  type Receipt = { shopId: string; importId: string; resultingVersion: number };
  let receipt: Receipt | undefined;
  if (resume) {
    try {
      receipt = await api<Receipt>(endpoint + "/" + importId, session);
    } catch (e) {
      if (!(
        e instanceof Error &&
        ["404", "NOT_FOUND", "CART_IMPORT_NOT_FOUND"].includes(e.message)
      ))
        throw e;
    }
  }
  receipt ??= await api<Receipt>(endpoint, session, {
    importId,
    expectedVersion,
    lines: payload(cart.lines),
  });
  if (
    receipt.shopId !== cart.shopId ||
    receipt.importId !== importId ||
    receipt.resultingVersion !== expectedVersion + 1
  )
    throw Error("receipt");
  await lock(() => {
    if (same(guest(cart.shopId), cart)) save(cart.shopId, cart);
  });
}
