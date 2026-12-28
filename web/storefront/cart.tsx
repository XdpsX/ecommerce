"use client";
import Link from "next/link";
import { clearAttempt, restore, canCheckout, ready } from "./checkout-model";
import {
  createContext,
  useContext,
  useState,
  useEffect,
  useRef,
  type ReactNode,
} from "react";
import { money, imageUrl } from "./catalog";
import {
  changed,
  documentFor,
  edit,
  freeze,
  observe,
  payload,
  validQuantity,
  type GuestCart,
  type Line,
} from "./cart-model";
import {
  api,
  guest,
  guests,
  importFrozen,
  lock,
  pathFor,
  quote,
  resetCorrupt,
  save,
  storageMode,
  type Index,
  type Session,
  type View,
  type Fact,
} from "./cart-api";

type State = {
  en: boolean;
  session?: Session | null;
  refresh: () => void;
  revision: number;
  warn: () => void;
};
const Context = createContext<State>(null!);
export function useCart() {
  const ctx = useContext(Context);
  return {
    ...ctx,
    root: ctx.en ? "/en" : "/vi",
    t: (vi: string, en: string) => (ctx.en ? en : vi),
  };
}
function notify(subject?: string | null) {
  if (typeof BroadcastChannel === "undefined") return;
  const channel = new BroadcastChannel("nep-session");
  channel.postMessage({ subject });
  channel.close();
}
export function CartProvider({
  en,
  children,
}: {
  en: boolean;
  children: ReactNode;
}) {
  const [session, set] = useState<Session | null>();
  const subject = useRef<string | null>(null);
  const [revision, bump] = useState(0);
  const [temporary, warn] = useState(false);
  const [retry, reload] = useState(0);
  useEffect(() => {
    let generation = 0;
    const load = async () => {
      const current = ++generation;
      const s = await api<Session>("session").catch((e) => {
        if (current === generation && e.status === 401) clearAttempt();
        return null;
      });
      if (current !== generation) return;
      if (s) restore(s.subject);
      subject.current = s?.subject ?? null;
      set((old) =>
        old &&
        s &&
        old.subject === s.subject &&
        old.csrfToken === s.csrfToken &&
        old.capabilities?.join() === s.capabilities?.join()
          ? old
          : s,
      );
    };
    const invalidate = () => {
      generation++;
      set(undefined);
    };
    const show = (e: PageTransitionEvent) => {
      if (e.persisted) void load();
    };
    const storage = (e: StorageEvent) => {
      if (!e.key || e.key.startsWith("nep:cart:")) bump((n) => n + 1);
    };
    const channel =
      typeof BroadcastChannel !== "undefined"
        ? new BroadcastChannel("nep-session")
        : null;
    if (channel)
      channel.onmessage = (event) => {
        if (event.data.subject === subject.current) return;
        clearAttempt();
        invalidate();
        // The initiating tab broadcasts before its logout POST invalidates the cookie.
        if (event.data.subject === undefined) {
          subject.current = null;
          set(null);
          return;
        }
        void load();
      };
    warn(storageMode());
    void load();
    addEventListener("storage", storage);
    addEventListener("focus", load);
    addEventListener("pagehide", invalidate);
    addEventListener("pageshow", show);
    return () => {
      generation++;
      channel?.close();
      removeEventListener("storage", storage);
      removeEventListener("focus", load);
      removeEventListener("pagehide", invalidate);
      removeEventListener("pageshow", show);
    };
  }, [retry]);
  useEffect(() => {
    if (session) notify(session.subject);
  }, [session?.subject]);
  return (
    <Context.Provider
      value={{
        en,
        session,
        refresh: () => reload((v) => v + 1),
        revision,
        warn: () => warn(storageMode()),
      }}
    >
      {temporary && (
        <p className="notice" role="status">
          {en
            ? "Cart is held in this tab only. Leaving or signing in may clear it."
            : "Giỏ chỉ lưu tạm trong tab này. Rời trang hoặc đăng nhập có thể làm mất giỏ."}
        </p>
      )}
      {children}
    </Context.Provider>
  );
}
export function CartNavigation({
  shop,
  returnTo,
}: {
  shop?: string;
  returnTo?: string;
}) {
  const { root, t, session, refresh } = useCart();
  const path = returnTo ?? root + (shop ? "/shops/" + shop : "") + "/cart";
  return (
    <div className="account">
      <Link href={root + "/cart"}>{t("Giỏ hàng", "Cart")}</Link>
      {session?.capabilities?.includes("customer-order:read") && (
        <Link href={root + "/orders"}>{t("Đơn hàng", "My orders")}</Link>
      )}
      {session === null ? (
        <button onClick={refresh}>{t("Thử lại", "Retry")}</button>
      ) : session?.authenticated ? (
        <form
          method="post"
          action="/api/storefront/logout"
          onSubmit={() => {
            clearAttempt();
            notify();
          }}
        >
          <input type="hidden" name="_csrf" value={session.csrfToken} />
          <input type="hidden" name="lang" value={root.slice(1)} />
          <span title={session.displayName ?? ""}>{session.displayName}</span>
          <button>{t("Đăng xuất", "Sign out")}</button>
        </form>
      ) : (
        <a
          href={
            "/oauth2/authorization/storefront?returnTo=" +
            encodeURIComponent(path)
          }
        >
          {t("Đăng nhập", "Sign in")}
        </a>
      )}
    </div>
  );
}
function Loading() {
  const { session, t, refresh } = useCart();
  return session === null ? (
    <Failure retry={refresh} />
  ) : (
    <p role="status">{t("Đang tải giỏ hàng…", "Loading cart…")}</p>
  );
}
function Failure({
  retry,
  corrupt = false,
  oversized = false,
}: {
  retry: () => void;
  corrupt?: boolean;
  oversized?: boolean;
}) {
  const { t } = useCart();
  return (
    <div className="basket" role="alert">
      {oversized
        ? t(
            "Giỏ khách vượt 256 KiB. Bạn có thể xóa các giỏ chưa gộp. Giữ lại các lượt gộp đang chờ.",
            "Guest storage exceeds 256 KiB. Reset guest carts to continue. Pending imports are retained.",
          )
        : corrupt
          ? t(
              "Dữ liệu giỏ trên thiết bị bị lỗi. Xóa các giỏ lỗi để tiếp tục.",
              "Invalid local cart data. Reset damaged carts to continue.",
            )
          : t("Chưa thể tải giỏ hàng.", "Cart unavailable.")}
      <button
        onClick={async () => {
          try {
            if (corrupt || oversized) await resetCorrupt(oversized);
          } finally {
            retry();
          }
        }}
      >
        {oversized
          ? t("Xóa giỏ khách", "Reset guest carts")
          : corrupt
            ? t("Xóa giỏ lỗi", "Reset damaged carts")
            : t("Thử lại", "Try again")}
      </button>
    </div>
  );
}
function Empty() {
  const { t, root } = useCart();
  return (
    <>
      <p>{t("Giỏ hàng đang trống.", "Your cart is empty.")}</p>
      <a className="button" href={root + "/products"}>
        {t("Xem sản phẩm", "Explore products")} →
      </a>
    </>
  );
}
export function CartOverview({
  page,
  logout,
}: {
  page: number;
  logout: string | null;
}) {
  const { session } = useCart();
  return (
    <Overview key={session?.subject ?? "guest"} page={page} logout={logout} />
  );
}
function Overview({ page, logout }: { page: number; logout: string | null }) {
  const { session, root, t, revision } = useCart();
  const [index, set] = useState<Index>();
  const [error, fail] = useState("");
  const [retry, bump] = useState(0);
  useEffect(() => {
    let active = true;
    set(undefined);
    fail("");
    if (!session) return;
    async function load(s: Session) {
      let local;
      try {
        local = guests().filter(
          (c) => !c.pendingImport || c.pendingImport.subject === s.subject,
        );
      } catch (e) {
        if (active)
          fail(e instanceof Error && e.message === "size" ? "size" : "corrupt");
        return;
      }
      const result: Index = s.subject
        ? await api<Index>("customer/carts?page=" + page, s)
        : { items: [], hasNext: local.length > (page + 1) * 24 };
      if (!s.subject) {
        const visible = local
          .sort((a, b) => a.shopId.localeCompare(b.shopId))
          .slice(page * 24, (page + 1) * 24);
        result.items = await Promise.all(
          visible.map(async (c) => ({
            shopId: c.shopId,
            shopName: await quote(c.shopId, [])
              .then((v) => v.shopName)
              .catch(() => null),
            lineCount: c.lines.length,
          })),
        );
      }
      if (!active) return;
      if (!page && s.subject)
        for (const c of local)
          if (!result.items.some((i) => i.shopId === c.shopId))
            result.items.push({
              shopId: c.shopId,
              shopName: null,
              lineCount: c.lines.length,
            });
      set(result);
    }
    void load(session).catch(() => {
      if (active) fail("outage");
    });
    return () => {
      active = false;
    };
  }, [session, page, revision, retry]);
  return (
    <div className="basket">
      <h1>{t("Giỏ hàng", "Your cart")}</h1>
      {logout === "unconfirmed" && (
        <p role="alert">
          {t(
            "Chưa xác nhận đăng xuất tại Identity.",
            "Identity sign-out was not confirmed.",
          )}
        </p>
      )}
      <p>
        {t(
          "Mỗi cửa hàng có một giỏ và đơn hàng riêng.",
          "Each shop has a separate cart and order.",
        )}
      </p>
      {error ? (
        <Failure
          oversized={error === "size"}
          corrupt={error === "corrupt"}
          retry={() => bump((n) => n + 1)}
        />
      ) : !session || !index ? (
        <Loading />
      ) : !index.items.length ? (
        <Empty />
      ) : (
        index.items.map((i) => (
          <Link
            className="cart-shop"
            key={i.shopId}
            href={root + "/shops/" + i.shopId + "/cart"}
          >
            <strong>
              {i.shopName ?? t("Cửa hàng ", "Shop ") + i.shopId.slice(0, 8)}
            </strong>
            <span>
              {i.lineCount} {t("mặt hàng", "items")} ·{" "}
              {t("Xem giỏ", "View cart")} →
            </span>
          </Link>
        ))
      )}
      <div className="row">
        {page > 0 && (
          <a href={"?page=" + (page - 1)}>← {t("Trang trước", "Previous")}</a>
        )}
        {index?.hasNext && (
          <a href={"?page=" + (page + 1)}>{t("Trang sau", "Next")} →</a>
        )}
      </div>
    </div>
  );
}
function Quantity({
  value,
  set,
  label,
}: {
  value: string;
  set: (v: string) => void;
  label: string;
}) {
  const { t } = useCart();
  return (
    <label>
      {label}
      <input
        type="number"
        min={1}
        max={999}
        required
        value={value}
        onChange={(e) => set(e.target.value)}
        aria-invalid={!validQuantity(Number(value))}
      />
      {!validQuantity(Number(value)) && (
        <small role="alert">
          {t("Nhập số nguyên 1–999", "Enter 1–999 whole units")}
        </small>
      )}
    </label>
  );
}
function write(shop: string, s: Session, version: number, lines: Line[]) {
  return api<View>(
    pathFor(shop),
    s,
    { expectedVersion: version, lines: payload(lines) },
    "PUT",
  );
}
export function AddToCart({
  shop,
  skuId,
  productId,
  available,
}: {
  shop: string;
  skuId: string;
  productId: string;
  available: boolean;
}) {
  const { session } = useCart();
  return (
    <ProductAction
      key={session?.subject ?? "guest"}
      {...{ shop, skuId, productId, available }}
    />
  );
}
function ProductAction({
  shop,
  skuId,
  productId,
  available,
}: {
  shop: string;
  skuId: string;
  productId: string;
  available: boolean;
}) {
  const { session, t, root, warn, refresh } = useCart();
  const [amount, set] = useState("1");
  const [busy, wait] = useState(false);
  const [message, say] = useState("");
  const [uncertain, block] = useState(false);
  async function add(s: Session) {
    wait(true);
    say("");
    const item = { productId, skuId, quantity: Number(amount) };
    let sent = false;
    try {
      const local = guest(shop);
      if (
        local &&
        (!local.pendingImport || local.pendingImport.subject === s.subject) &&
        s.subject
      )
        throw Error("review");
      if (!s.subject && local?.pendingImport) throw Error("review");
      if (s.subject) {
        const current = await api<View>(pathFor(shop), s);
        const lines = edit(payload(current.lines), item, true);
        sent = true;
        await write(shop, s, current.version, lines);
      } else {
        const lines = edit(local?.lines ?? [], item, true);
        const q = await quote(shop, lines);
        const fact = q.lines.find((l) => l.skuId === skuId);
        if (!fact || fact.status === "UNAVAILABLE") throw Error("unavailable");
        await lock(() =>
          save(
            shop,
            local,
            documentFor(shop, observe(lines, skuId, fact.unitPrice)),
          ),
        );
        warn();
      }
      say(t("Đã thêm vào giỏ.", "Added to cart."));
    } catch (e) {
      if (sent) block(true);
      if (s.subject) refresh();
      say(
        e instanceof Error && e.message === "review"
          ? t(
              "Mở giỏ để kiểm tra lần gộp đang chờ trước khi thêm hàng.",
              "Open your cart to review the pending merge before adding items.",
            )
          : e instanceof Error && e.message === "limit"
            ? t(
                "Tối đa 50 mặt hàng, mỗi loại 999.",
                "Limit of 50 items, 999 units each.",
              )
            : t(
                "Chưa xác nhận thêm hàng. Kiểm tra giỏ trước khi thử lại.",
                "Addition unconfirmed. Review your cart before retrying.",
              ),
      );
    } finally {
      wait(false);
    }
  }
  return (
    <div className="basket add">
      <Quantity value={amount} set={set} label={t("Số lượng", "Quantity")} />
      <button
        className="button"
        disabled={
          !session ||
          !available ||
          busy ||
          uncertain ||
          !validQuantity(Number(amount))
        }
        onClick={() => session && add(session)}
      >
        {t("Thêm vào giỏ", "Add to cart")}
      </button>
      <p role="status">{message}</p>
      <Link href={root + "/shops/" + shop + "/cart"}>
        {t("Xem giỏ", "View cart")} →
      </Link>
    </div>
  );
}

type Loaded = { view: View; local?: GuestCart; review?: View; reason?: string };
async function loadShop(
  shop: string,
  s: Session,
  active: () => boolean,
): Promise<Loaded> {
  let local;
  try {
    local = guest(shop);
  } catch {
    throw Error("corrupt");
  }
  if (local?.pendingImport && local.pendingImport.subject !== s.subject)
    local = undefined;
  if (!s.subject) return { view: await quote(shop, local?.lines ?? []), local };
  const account = () => api<View>(pathFor(shop), s);
  const view = await account();
  if (!local) return { view };
  if (local.reviewOnly)
    return {
      view,
      review: await quote(shop, local.lines),
      local,
      reason: "review",
    };
  const subject = s.subject;
  const frozen = await lock(() => {
    if (!active()) return;
    const current = guest(shop);
    if (
      !current ||
      (current.pendingImport?.subject &&
        current.pendingImport.subject !== subject)
    )
      return;
    if (current.generationId !== local?.generationId || current.reviewOnly)
      throw Error("stale");
    const pending = freeze(current, subject, view.version);
    if (!current.pendingImport) save(shop, current, pending);
    return pending;
  });
  if (!frozen || !active()) return { view: active() ? await account() : view };
  try {
    await importFrozen(frozen, s, !!local.pendingImport);
  } catch (e) {
    const reason = e instanceof Error ? e.message : "";
    if (
      ![
        "CART_MERGE_LIMIT",
        "CART_VERSION_CONFLICT",
        "CART_IMPORT_REUSED",
      ].includes(reason)
    )
      throw Error("pending");
    return {
      view: await account(),
      review: await quote(shop, frozen.lines),
      local: frozen,
      reason,
    };
  }
  return { view: await account() };
}

export function ShopCart({ shop }: { shop: string }) {
  const { session } = useCart();
  return session ? (
    <ShopEditor key={shop + session.subject} shop={shop} s={session} />
  ) : (
    <Loading />
  );
}
function ShopEditor({ shop, s }: { shop: string; s: Session }) {
  const { t, root, en, revision, warn, refresh } = useCart();
  const [data, set] = useState<Loaded>();
  const [error, fail] = useState("");
  const [retry, bump] = useState(0);
  const [busy, wait] = useState(false);
  const [message, say] = useState("");
  const [draft, change] = useState<Record<string, string>>({});
  const [stale, block] = useState(false);
  const focus = useRef<number | null>(null);
  const container = useRef<HTMLDivElement>(null);
  const reload = () => {
    bump((n) => n + 1);
    refresh();
  };
  useEffect(() => {
    let active = true;
    fail("");
    set(undefined);
    loadShop(shop, s, () => active)
      .then((d) => {
        if (active) set(d);
      })
      .catch((e) => {
        if (active) fail(e.message || "error");
      });
    return () => {
      active = false;
    };
  }, [shop, s, retry, revision]);
  useEffect(() => {
    if (data && focus.current !== null) {
      const controls =
        container.current?.querySelectorAll<HTMLInputElement>("input");
      const index = focus.current;
      focus.current = null;
      (
        controls?.[Math.min(index, controls.length - 1)] ??
        container.current?.querySelector("a")
      )?.focus();
    }
  }, [data, busy]);
  if (error)
    return (
      <>
        {error === "pending" && (
          <p role="alert">
            {t(
              "Chưa xác nhận gộp giỏ. Thử lại để kiểm tra cùng lần gộp.",
              "Merge unconfirmed. Retry to check the same import.",
            )}
          </p>
        )}
        <Failure retry={reload} corrupt={error === "corrupt"} />
      </>
    );
  if (!data) return <Loading />;
  const { view, local, review, reason } = data;
  const active = review ?? view;
  async function update(line: Fact, index: number, remove = false) {
    const quantity = remove ? 0 : Number(draft[line.skuId] ?? line.quantity);
    wait(true);
    say("");
    try {
      if (s.subject && !review) {
        const lines = edit(payload(view.lines), { ...line, quantity });
        const result = await write(shop, s, view.version, payload(lines));
        set({ view: result });
      } else {
        if (!local) throw Error("stale");
        const old = local.lines.find((l) => l.skuId === line.skuId)!;
        const lines = edit(local.lines, { ...old, quantity });
        const result = await quote(shop, lines);
        const price =
          result.lines.find((l) => l.skuId === line.skuId)?.unitPrice ?? null;
        const next = documentFor(shop, observe(lines, line.skuId, price));
        const saved =
          review && s.subject
            ? { ...freeze(next, s.subject, view.version), reviewOnly: true }
            : next;
        await lock(() => save(shop, local, saved));
        warn();
        if (review)
          set({
            view,
            local: lines.length ? saved : undefined,
            review: lines.length ? result : undefined,
            reason,
          });
        else set({ view: result, local: saved });
      }
      if (remove) focus.current = index;
      change((prev) => {
        const values = { ...prev };
        delete values[line.skuId];
        return values;
      });
      say(
        remove
          ? t("Đã xóa mặt hàng.", "Item removed.")
          : t("Đã cập nhật.", "Cart updated."),
      );
    } catch (e) {
      if (s.subject && !review) {
        block(true);
        say(
          t(
            "Chưa xác nhận thay đổi. Đối chiếu với giỏ hiện tại trước khi lưu lại.",
            "Change unconfirmed. Compare with the current cart before saving again.",
          ),
        );
        try {
          set({ view: await api<View>(pathFor(shop), s) });
        } catch {
          set(undefined);
          fail("outage");
          refresh();
        }
      } else
        say(
          t(
            "Không thể lưu. Hãy tải lại để kiểm tra giỏ.",
            "Could not save. Reload to check the cart.",
          ),
        );
    } finally {
      wait(false);
    }
  }
  async function merge() {
    if (!local || !s.subject) return;
    wait(true);
    try {
      const next = freeze(
        documentFor(shop, local.lines),
        s.subject,
        view.version,
      );
      await lock(() => save(shop, local, next));
      reload();
    } catch {
      fail("stale");
    } finally {
      wait(false);
    }
  }
  function items(cart: View, editable: boolean, guestLines?: GuestCart) {
    return cart.lines.map((l, index) => {
      const old = guestLines?.lines.find((g) => g.skuId === l.skuId);
      const value = draft[l.skuId] ?? String(l.quantity);
      const photo = imageUrl(l.image);
      const name = l.name ?? t("Sản phẩm không khả dụng", "Unavailable item");
      return (
        <article key={l.skuId} className="cart-line">
          {photo ? (
            <img src={photo} alt="" />
          ) : (
            <div className="no-photo" aria-hidden>
              —
            </div>
          )}
          <div>
            <h3>{name}</h3>
            <p>{l.variant}</p>
            {l.unitPrice !== null && (
              <p>
                {money(l.unitPrice, en)} × {l.quantity}
              </p>
            )}
            {(old ? changed(old, l.unitPrice) : l.priceChanged) && (
              <p className="attention">
                {t("Giá đã thay đổi", "Price changed")}
              </p>
            )}
            {l.status === "INSUFFICIENT_STOCK" && (
              <p className="attention">
                {t(
                  "Không đủ hàng cho số lượng này",
                  "Not enough stock for this quantity",
                )}
              </p>
            )}
            {editable && (
              <div className="edit-line">
                <Quantity
                  label={t("Số lượng", "Quantity")}
                  value={value}
                  set={(v) => change((prev) => ({ ...prev, [l.skuId]: v }))}
                />
                <button
                  disabled={
                    busy ||
                    stale ||
                    !validQuantity(Number(value)) ||
                    Number(value) === l.quantity
                  }
                  onClick={() => update(l, index)}
                >
                  {t("Cập nhật", "Update")}
                </button>
                <button
                  disabled={busy || stale}
                  aria-label={t("Xóa ", "Remove ") + name}
                  onClick={() => update(l, index, true)}
                >
                  {t("Xóa", "Remove")}
                </button>
              </div>
            )}
          </div>
          <strong>
            {l.lineSubtotal !== null ? money(l.lineSubtotal, en) : "—"}
          </strong>
        </article>
      );
    });
  }
  return (
    <div className="basket" ref={container}>
      <Link href={root + "/cart"}>← {t("Tất cả giỏ hàng", "All carts")}</Link>
      <h1>{view.shopName ?? t("Giỏ hàng", "Your cart")}</h1>
      <p role="status">{message}</p>
      {stale && (
        <button onClick={() => block(false)}>
          {t(
            "Đã xem giỏ hiện tại, tiếp tục chỉnh sửa",
            "I’ve reviewed the current cart. Continue editing",
          )}
        </button>
      )}
      {!active.lines.length ? (
        <Empty />
      ) : (
        <div className="cart-layout">
          <div>
            {review && (
              <>
                <p className="attention" role="alert">
                  {reason === "CART_MERGE_LIMIT"
                    ? t(
                        "Tổng vượt 50 mặt hàng hoặc 999 mỗi loại. Điều chỉnh giỏ khách.",
                        "Over 50 items or 999 units each. Adjust your guest cart.",
                      )
                    : t(
                        "Giỏ đã thay đổi. Kiểm tra hai giỏ trước khi gộp.",
                        "Cart changed. Review both carts before merging.",
                      )}
                </p>
                <h2>{t("Giỏ tài khoản", "Account cart")}</h2>
                {items(view, false)}
                <h2>{t("Giỏ khách", "Guest cart")}</h2>
              </>
            )}
            {items(active, true, local)}
            {review && reason !== "CART_IMPORT_REUSED" && (
              <button
                className="button"
                disabled={
                  busy ||
                  active.lines.some(
                    (l) =>
                      draft[l.skuId] !== undefined &&
                      Number(draft[l.skuId]) !== l.quantity,
                  )
                }
                onClick={merge}
              >
                {t("Gộp vào giỏ tài khoản", "Merge into account cart")}
              </button>
            )}
          </div>
          <aside>
            <h2>
              {review
                ? t("Tạm tính giỏ khách", "Guest subtotal")
                : t("Tạm tính", "Merchandise subtotal")}
            </h2>
            <strong>{money(active.subtotal, en)}</strong>
            {active.hasIssues && (
              <p className="attention">
                {t(
                  "Không tính mặt hàng không khả dụng. Giá hàng thiếu chỉ để tham khảo.",
                  "Unavailable items excluded. Insufficient stock amounts are estimates.",
                )}
              </p>
            )}
            <p>
              {t(
                "Chưa giữ hàng. Giá và tồn kho sẽ được kiểm tra lại.",
                "Items are not reserved. Prices and stock will be checked again.",
              )}
            </p>
            {!s.subject ? (
              <a
                className="button"
                href={
                  "/oauth2/authorization/storefront?returnTo=" +
                  encodeURIComponent(root + "/shops/" + shop + "/cart")
                }
              >
                {t("Đăng nhập để đặt hàng", "Sign in to order")}
              </a>
            ) : !review &&
              canCheckout(s) &&
              ready(active) &&
              !busy &&
              !stale &&
              !active.lines.some(
                (l) =>
                  draft[l.skuId] !== undefined &&
                  Number(draft[l.skuId]) !== l.quantity,
              ) ? (
              <Link
                className="button"
                href={root + "/shops/" + shop + "/checkout"}
              >
                {t("Đặt hàng", "Checkout")} →
              </Link>
            ) : null}
          </aside>
        </div>
      )}
    </div>
  );
}
