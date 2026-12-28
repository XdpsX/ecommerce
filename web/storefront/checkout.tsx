"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";
import Link from "next/link";
import { useCart } from "./cart";
import { api, guest, pathFor, type Session, type View } from "./cart-api";
import { money } from "./catalog";
import {
  canCheckout,
  clearAttempt,
  createAttempt,
  fields,
  limits,
  matches,
  normalized,
  outcome,
  ready,
  remember,
  restore,
  total,
  type Attempt,
  type Field,
  type Recipient,
  type State,
} from "./checkout-model";

type Summary = {
  shopId: string;
  orderId: string;
  placedAt: string;
  status: string;
  paymentStatus: string;
  total: string;
  currency: string;
};
type Detail = Summary &
  Recipient & {
    lines: {
      skuId: string;
      productName: string;
      skuCode: string;
      selections: { optionName: string; valueName: string }[];
      quantity: number;
      unitPrice: string;
      lineTotal: string;
    }[];
  };
const endpoint = (shop: string) => "customer/shops/" + shop + "/orders";
const orderPath = (root: string, shop: string, id: string) =>
  root + "/shops/" + shop + "/orders/" + id;

function sessionChanged(error: unknown) {
  return (
    error instanceof Error &&
    (("status" in error && error.status === 401) ||
      error.message === "CART_SESSION_CHANGED")
  );
}

function Private({
  path,
  placing = false,
  children,
}: {
  path: string;
  placing?: boolean;
  children: (s: Session) => ReactNode;
}) {
  const { session, t, root, refresh } = useCart();
  if (session === undefined)
    return (
      <p role="status">{t("Đang kiểm tra phiên…", "Checking session…")}</p>
    );
  if (session === null)
    return (
      <div className="basket">
        <p role="alert">
          {t(
            "Không thể xác nhận phiên. Hãy kiểm tra đơn hàng trước khi đặt lại.",
            "Session unavailable. Check your orders before placing again.",
          )}
        </p>
        <button onClick={refresh}>{t("Thử lại", "Retry")}</button>
      </div>
    );
  if (!session.subject)
    return (
      <a
        className="button"
        href={
          "/oauth2/authorization/storefront?returnTo=" +
          encodeURIComponent(root + path)
        }
      >
        {t("Đăng nhập để tiếp tục", "Sign in to continue")}
      </a>
    );
  if (
    placing
      ? !canCheckout(session)
      : !session.capabilities?.includes("customer-order:read")
  )
    return (
      <p role="alert">
        {t(
          "Tài khoản chưa có quyền thực hiện thao tác này.",
          "Your account does not have permission for this action.",
        )}
      </p>
    );
  return (
    <div className="basket checkout" key={session.subject + path}>
      {children(session)}
    </div>
  );
}

export function Checkout({ shop }: { shop: string }) {
  return (
    <Private path={"/shops/" + shop + "/checkout"} placing>
      {(s) => <Review shop={shop} session={s} />}
    </Private>
  );
}
function Review({ shop, session }: { shop: string; session: Session }) {
  const { root, t, en, refresh } = useCart();
  const subject = session.subject!;
  const [state, set] = useState<State>({ kind: "EDITING" });
  const [cart, show] = useState<View>();
  const [retry, reload] = useState(0);
  const [warning, warn] = useState(false);
  const [problem, say] = useState("");
  const [original, found] = useState("");
  const [checked, mark] = useState(false);
  const [recipient, edit] = useState<Recipient>({
    recipientName: "",
    phone: "",
    address: "",
    note: "",
  });
  const [invalid, flag] = useState<Field[]>([]);
  const live = useRef(false);
  const sending = useRef(false);
  const shopPath = root + "/shops/" + shop;
  const labels = {
    recipientName: t("Người nhận", "Recipient name"),
    phone: t("Số điện thoại", "Phone number"),
    address: t("Địa chỉ nhận hàng", "Delivery address"),
    note: t("Ghi chú (không bắt buộc)", "Note (optional)"),
  };
  function confirmed(a: Attempt, r: Summary) {
    if (!matches(a, r)) throw Error("receipt");
    if (!live.current) return;
    clearAttempt();
    set({ kind: "CONFIRMED", orderId: r.orderId });
  }
  async function check(a: Attempt) {
    if (sending.current) return;
    sending.current = true;
    mark(false);
    try {
      const r = await api<Summary>(
        endpoint(shop) + "/" + a.body.orderId + "/placement",
        session,
      );
      confirmed(a, r);
    } catch (e) {
      if (live.current) {
        mark(true);
        if (sessionChanged(e)) refresh();
      }
    } finally {
      sending.current = false;
    }
  }
  useEffect(() => {
    live.current = true;
    let current = true;
    const pending = restore(subject);
    if (pending) {
      set({ kind: "UNCERTAIN", attempt: pending });
      if (pending.shop === shop) void check(pending);
    } else {
      show(undefined);
      say("");
      void (async () => {
        const local = guest(shop);
        if (
          local &&
          (!local.pendingImport || local.pendingImport.subject === subject)
        ) {
          if (current)
            say(
              t(
                "Hãy gộp giỏ khách trước khi đặt hàng.",
                "Resolve your guest cart first.",
              ),
            );
          return;
        }
        const result = await api<View>(pathFor(shop), session);
        if (current) show(result);
      })().catch((e) => {
        if (current) {
          say(t("Chưa tải được giỏ hàng.", "Cart unavailable."));
          if (sessionChanged(e)) refresh();
        }
      });
    }
    return () => {
      current = false;
      live.current = false;
    };
  }, [subject, shop, retry]);
  async function place(a: Attempt) {
    if (sending.current || !live.current) return;
    sending.current = true;
    set({ kind: "PENDING", attempt: a });
    mark(false);
    warn(!remember(a));
    try {
      const receipt = await api<Summary>(endpoint(shop), session, a.body);
      confirmed(a, receipt);
    } catch (e) {
      if (!live.current) return;
      const error = e as { status: number; message: string; orderId?: string };
      const result = outcome(a, error.status, error.message);
      set(result);
      if (result.kind === "REJECTED") {
        clearAttempt();
        if (error.message === "CHECKOUT_ALREADY_PLACED" && error.orderId)
          found(error.orderId);
      } else {
        sending.current = false;
        await check(a);
      }
    } finally {
      sending.current = false;
    }
  }
  function submit() {
    if (!cart || sending.current || state.kind !== "EDITING") return;
    const errors = fields.filter((f) => normalized(f, recipient[f]) === null);
    flag(errors);
    if (errors.length) {
      document.getElementById(errors[0])?.focus();
      return;
    }
    if (restore(subject)) {
      reload((n) => n + 1);
      return;
    }
    void place(createAttempt(subject, cart, recipient));
  }
  if (state.kind === "CONFIRMED")
    return (
      <>
        <div role="status">
          <h1>{t("Đã đặt hàng", "Order placed")}</h1>
        </div>
        <OrderRead session={session} shop={shop} order={state.orderId} />
      </>
    );
  if (state.kind === "PENDING" || state.kind === "UNCERTAIN") {
    const a = state.attempt;
    if (a.shop !== shop)
      return (
        <Link href={root + "/shops/" + a.shop + "/checkout"}>
          {t(
            "Kiểm tra đơn đang chờ tại cửa hàng khác",
            "Review pending order from another shop",
          )}{" "}
          →
        </Link>
      );
    return (
      <>
        <h1>{t("Xác nhận đặt hàng", "Order confirmation")}</h1>
        <p role="status">
          {state.kind === "PENDING"
            ? t("Đang đặt hàng…", "Placing order…")
            : t(
                "Chưa xác nhận được kết quả. Đơn có thể đã được tạo.",
                "Placement unconfirmed. Your order may already exist.",
              )}
        </p>
        <p>
          {a.body.orderId} · COD {money(total(a), en)}
        </p>
        {warning && (
          <p role="alert">
            {t(
              "Không thể lưu trên tab này. Nếu tải lại, hãy kiểm tra Đơn hàng.",
              "Tab storage unavailable. Check My orders after a reload.",
            )}
          </p>
        )}
        {state.kind === "UNCERTAIN" &&
          (checked ? (
            <div className="choices">
              <button onClick={() => check(a)}>
                {t("Kiểm tra biên nhận", "Check receipt")}
              </button>
              <button className="button" onClick={() => place(a)}>
                {t("Gửi lại đúng đơn này", "Retry this exact order")}
              </button>
            </div>
          ) : (
            <p>{t("Đang kiểm tra biên nhận…", "Checking receipt…")}</p>
          ))}
        <Link href={root + "/orders"}>
          {t("Đơn hàng của tôi", "My orders")} →
        </Link>
      </>
    );
  }
  if (original)
    return (
      <>
        <p role="alert">
          {t("Giỏ này đã được đặt hàng.", "This cart was already ordered.")}
        </p>
        <Link className="button" href={orderPath(root, shop, original)}>
          {t("Xem đơn gốc", "View original order")}
        </Link>
      </>
    );
  const back = <Link href={shopPath + "/cart"}>← {t("Giỏ hàng", "Cart")}</Link>;
  if (problem)
    return (
      <>
        {back}
        <p role="alert">{problem}</p>
        <button onClick={() => reload((n) => n + 1)}>
          {t("Thử lại", "Retry")}
        </button>
      </>
    );
  if (!cart)
    return <p role="status">{t("Đang kiểm tra giỏ…", "Checking cart…")}</p>;
  if (!ready(cart))
    return (
      <>
        {back}
        <p role="alert">
          {t(
            "Giỏ trống hoặc có mặt hàng không đủ số lượng. Kiểm tra lại giỏ.",
            "Your cart is empty or has unavailable items. Review your cart.",
          )}
        </p>
      </>
    );
  return (
    <>
      {back}
      <h1>{t("Đặt hàng", "Checkout")}</h1>
      <p className="checkout-shop">{cart.shopName}</p>
      {state.kind === "REJECTED" && (
        <div role="alert">
          <p>
            {t(
              "Đơn chưa được chấp nhận. Kiểm tra lại thông tin, giá và tồn kho.",
              "Order declined. Check your details, current prices and stock.",
            )}
          </p>
          <button
            onClick={() => {
              set({ kind: "EDITING" });
              show(undefined);
              reload((n) => n + 1);
            }}
          >
            {t("Tải giỏ để xem lại", "Reload cart for review")}
          </button>
        </div>
      )}
      <form
        className="checkout-layout"
        onSubmit={(e) => {
          e.preventDefault();
          submit();
        }}
        noValidate
      >
        <div>
          <h2>{t("Thông tin nhận hàng", "Delivery details")}</h2>
          {fields.map((k) => {
            const props = {
              id: k,
              required: k !== "note",
              value: recipient[k],
              "aria-invalid": invalid.includes(k),
              "aria-describedby": invalid.includes(k)
                ? k + "-error"
                : undefined,
              onChange: (e: { target: { value: string } }) => {
                edit({ ...recipient, [k]: e.target.value });
                flag(invalid.filter((f) => f !== k));
              },
            };
            return (
              <label key={k}>
                {labels[k]}
                {k === "note" ? (
                  <textarea rows={3} {...props} />
                ) : (
                  <input
                    type={k === "phone" ? "tel" : "text"}
                    autoComplete={
                      k === "phone"
                        ? "tel"
                        : k === "address"
                          ? "street-address"
                          : "name"
                    }
                    {...props}
                  />
                )}
                {invalid.includes(k) && (
                  <small className="attention" id={k + "-error"}>
                    {t(
                      "Kiểm tra nội dung. Số ký tự tối đa",
                      "Check this field. Maximum characters",
                    )}{" "}
                    {limits[k]}
                  </small>
                )}
              </label>
            );
          })}
        </div>
        <aside>
          <h2>{t("Đơn hàng", "Your order")}</h2>
          {cart.lines.map((l) => (
            <div className="checkout-line" key={l.skuId}>
              <div>
                <b>{l.name}</b>
                <p>{l.variant}</p>
                <p>
                  {l.quantity} × {money(l.unitPrice!, en)}
                </p>
                {l.priceChanged && (
                  <span className="attention">
                    {t("Giá đã thay đổi", "Price changed")}
                  </span>
                )}
              </div>
              <b>{money(l.lineSubtotal!, en)}</b>
            </div>
          ))}
          <div className="checkout-line">
            <b>{t("Trả khi nhận hàng", "Cash on delivery")}</b>
            <strong>{money(cart.subtotal, en)}</strong>
          </div>
          <p>
            {t(
              "Không phụ phí. Hàng chỉ được giữ khi đặt đơn thành công.",
              "No additional charges. Stock is reserved only when your order is placed.",
            )}
          </p>
          <button disabled={state.kind !== "EDITING"} className="button">
            {t("Đặt hàng COD", "Place COD order")} →
          </button>
        </aside>
      </form>
    </>
  );
}

export function CustomerOrder({
  shop,
  order,
}: {
  shop: string;
  order: string;
}) {
  return (
    <Private path={"/shops/" + shop + "/orders/" + order}>
      {(s) => <OrderRead session={s} shop={shop} order={order} standalone />}
    </Private>
  );
}
export function CustomerOrders({ page }: { page: number }) {
  return (
    <Private path="/orders">
      {(s) => <OrderRead key={page} session={s} page={page} />}
    </Private>
  );
}
function OrderRead({
  session,
  shop,
  order,
  standalone = false,
  page = 0,
}: {
  session: Session;
  shop?: string;
  order?: string;
  page?: number;
  standalone?: boolean;
}) {
  const { root, en, t, refresh } = useCart();
  const [detail, set] = useState<Detail>();
  const [list, index] = useState<{ items: Summary[]; hasNext: boolean }>();
  const [error, fail] = useState(0);
  const [retry, bump] = useState(0);
  useEffect(() => {
    let active = true;
    fail(0);
    const request =
      shop && order
        ? api<Detail>(endpoint(shop) + "/" + order, session).then((r) => {
            if (active) set(r);
          })
        : api<{ items: Summary[]; hasNext: boolean }>(
            "customer/orders?page=" + page,
            session,
          ).then((r) => {
            if (active) index(r);
          });
    request.catch((e) => {
      if (active) {
        fail(e.status ?? 500);
        if (sessionChanged(e)) refresh();
      }
    });
    return () => {
      active = false;
    };
  }, [retry, shop, order, page, session.subject]);
  const heading = t("Đơn hàng của tôi", "My orders");
  const status: Record<string, string> = {
    PLACED: t("Đã đặt", "Placed"),
    CONFIRMED: t("Đã xác nhận", "Confirmed"),
    SHIPPED: t("Đã gửi", "Shipped"),
    DELIVERED: t("Đã giao", "Delivered"),
    CANCELLED: t("Đã hủy", "Cancelled"),
    UNCOLLECTED: t("Chưa thu tiền", "Uncollected"),
    COLLECTED: t("Đã thu tiền", "Collected"),
    VOIDED: t("Đã hủy thu tiền", "Voided"),
  };
  const summary = (r: Summary) => (
    <div>
      <b>{new Date(r.placedAt).toLocaleString(en ? "en-US" : "vi-VN")}</b>
      <p>{r.orderId}</p>
      <p>
        {status[r.status]} · {status[r.paymentStatus]}
      </p>
      <strong>COD · {money(r.total, en)}</strong>
    </div>
  );
  const back = <Link href={root + "/orders"}>← {heading}</Link>;
  if (error)
    return (
      <>
        {order && back}
        <p role="alert">
          {error === 404
            ? t("Không tìm thấy đơn hàng.", "Order not found.")
            : t("Chưa tải được đơn hàng.", "Order details unavailable.")}
        </p>
        <button onClick={() => bump((n) => n + 1)}>
          {t("Thử lại", "Retry")}
        </button>
      </>
    );
  const Title = standalone ? "h1" : "h2";
  if (detail)
    return (
      <>
        {back}
        <div className="checkout-layout">
          <div>
            <Title>{t("Chi tiết đơn hàng", "Order details")}</Title>
            {detail.lines.map((l) => (
              <div className="checkout-line" key={l.skuId}>
                <div>
                  <b>{l.productName}</b>
                  <p>
                    {l.selections
                      .map((s) => s.optionName + ": " + s.valueName)
                      .join(" · ") || l.skuCode}
                  </p>
                  <p>
                    {l.quantity} × {money(l.unitPrice, en)}
                  </p>
                </div>
                <b>{money(l.lineTotal, en)}</b>
              </div>
            ))}
          </div>
          <aside>
            {summary(detail)}
            <h2>{t("Người nhận", "Recipient")}</h2>
            <p>{detail.recipientName}</p>
            <p>{detail.phone}</p>
            <p>{detail.address}</p>
            <p className="order-note">{detail.note}</p>
          </aside>
        </div>
      </>
    );
  if (!list)
    return <p role="status">{t("Đang tải đơn hàng…", "Loading orders…")}</p>;
  return (
    <>
      <h1>{heading}</h1>
      {!list.items.length && <p>{t("Chưa có đơn hàng.", "No orders yet.")}</p>}
      {list.items.map((r) => (
        <Link
          className="cart-shop"
          key={r.shopId + r.orderId}
          href={orderPath(root, r.shopId, r.orderId)}
        >
          {summary(r)}
          <span>{t("Chi tiết", "Details")} →</span>
        </Link>
      ))}
      <div className="row">
        {page > 0 && (
          <a href={"?page=" + (page - 1)}>← {t("Trang trước", "Previous")}</a>
        )}
        {list.hasNext && (
          <a href={"?page=" + (page + 1)}>{t("Trang tiếp", "Next")} →</a>
        )}
      </div>
    </>
  );
}
