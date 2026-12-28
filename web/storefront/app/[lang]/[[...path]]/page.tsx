import { Checkout, CustomerOrders, CustomerOrder } from "../../../checkout";
import { CartNavigation, CartOverview, ShopCart } from "../../../cart";
import { pageNumber } from "../../../catalog";
import { notFound } from "next/navigation";
import { Inspiration, InspirationMatches } from "../../../inspiration";
import { Discovery } from "../../../discovery";

type Props = {
  params: Promise<{ lang: string; path?: string[] }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
};
const uuid = /^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/i;

export async function generateMetadata({ params }: Props) {
  const { lang, path = [] } = await params;
  const titles: Record<string, string[]> = {
    cart: ["Giỏ hàng", "Cart"],
    checkout: ["Đặt hàng", "Checkout"],
    orders: ["Đơn hàng của tôi", "My orders"],
    order: ["Chi tiết đơn hàng", "Order details"],
    products: ["Sản phẩm", "Products"],
    shops: ["Cửa hàng", "Shops"],
    rooms: ["Không gian", "Rooms"],
    categories: ["Danh mục", "Categories"],
    search: ["Tìm kiếm", "Search"],
    "": ["Cảm hứng cho tổ ấm", "Home inspiration"],
  };
  const section = path[2] === "orders" ? "order" : (path[2] ?? path[0] ?? "");
  return { title: titles[section]?.[Number(lang === "en")] ?? "Nếp" };
}

export default async function Page({ params, searchParams }: Props) {
  const { lang, path = [] } = await params;
  const [route = "", id, kind, product] = path;
  const en = lang === "en";
  const root = "/" + lang;
  const nav = {
    products: en ? "Products" : "Sản phẩm",
    shops: en ? "Shops" : "Cửa hàng",
    categories: en ? "Categories" : "Danh mục",
    rooms: en ? "Rooms" : "Không gian",
  };
  if (
    route &&
    route !== "cart" &&
    route !== "orders" &&
    route !== "search" &&
    !Object.hasOwn(nav, route)
  )
    notFound();
  if (route === "shops") {
    if (
      (id && !uuid.test(id)) ||
      (path.length > 2 &&
        !(path.length === 3 && (kind === "cart" || kind === "checkout")) &&
        (path.length !== 4 ||
          (kind !== "products" && kind !== "orders") ||
          !uuid.test(product)))
    )
      notFound();
  } else if (
    path.length > 2 ||
    (id &&
      (route === "orders" ||
        route === "cart" ||
        route === "products" ||
        route === "search"))
  )
    notFound();
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(await searchParams))
    if (typeof value === "string") query.set(key, value);
  const q = Array.from((query.get("q") ?? "").trim())
    .slice(0, 80)
    .join("");
  const alternate =
    (en ? "/vi" : "/en") +
    path.map((p) => "/" + encodeURIComponent(p)).join("") +
    (query.size ? "?" + query : "");
  const brand = (
    <a className="brand" href={root}>
      <svg
        aria-hidden
        width="36"
        height="36"
        viewBox="0 0 24 24"
        stroke="currentColor"
        fill="none"
        strokeWidth="1.7"
      >
        <path d="M2 21V10L12 2l10 8v11M6 21v-9l6-5 6 5v9M10 21v-7l2-2 2 2v7" />
      </svg>
      Nếp
    </a>
  );
  const prompt = en ? "Find products, shops…" : "Tìm sản phẩm, cửa hàng…";
  return (
    <>
      <a href="#main" className="skip">
        {en ? "Skip to content" : "Đến nội dung"}
      </a>
      <header>
        {brand}
        <nav>
          {Object.entries(nav).map(([key, label]) => (
            <a
              key={key}
              href={root + "/" + key}
              aria-current={route === key ? "page" : undefined}
            >
              {label}
            </a>
          ))}
        </nav>
        <form role="search" action={root + "/search"}>
          <input
            type="search"
            name="q"
            maxLength={80}
            defaultValue={q}
            placeholder={prompt}
            aria-label={prompt}
          />
          <button aria-label={en ? "Search" : "Tìm kiếm"}>
            <svg
              width="22"
              height="22"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
            >
              <path d="M18 10a8 8 0 1 1-16 0 8 8 0 1 1 16 0Zm-2 6 6 6" />
            </svg>
          </button>
        </form>
        <CartNavigation
          returnTo={
            route === "orders" || kind === "checkout" || kind === "orders"
              ? root + "/" + path.join("/").toLowerCase()
              : undefined
          }
          shop={route === "shops" ? id?.toLowerCase() : undefined}
        />
        <a
          className="lang"
          href={alternate}
          lang={en ? "vi" : "en"}
          aria-label={en ? "Tiếng Việt" : "English"}
        >
          {en ? "VI" : "EN"}
        </a>
      </header>
      <main id="main">
        {route === "orders" ? (
          <CustomerOrders page={pageNumber(query.get("page") ?? "")} />
        ) : kind === "orders" ? (
          <CustomerOrder
            shop={id.toLowerCase()}
            order={product.toLowerCase()}
          />
        ) : kind === "checkout" ? (
          <Checkout shop={id.toLowerCase()} />
        ) : route === "cart" ? (
          <CartOverview
            page={pageNumber(query.get("page") ?? "")}
            logout={query.get("logout")}
          />
        ) : kind === "cart" && route === "shops" ? (
          <ShopCart key={id} shop={id.toLowerCase()} />
        ) : !route || route === "rooms" || route === "categories" ? (
          <Inspiration
            root={root}
            route={route}
            id={id}
            room={query.get("room")}
          />
        ) : (
          <Discovery
            root={root}
            route={route}
            shopId={id}
            productId={product}
            query={query}
            q={q}
          />
        )}
        {route === "search" && q && <InspirationMatches root={root} q={q} />}
      </main>
      <footer>
        {brand}
        <span>{en ? "Illustrative interiors" : "Không gian minh họa"}</span>
      </footer>
    </>
  );
}
