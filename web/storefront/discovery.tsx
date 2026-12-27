import { AddToCart } from "./cart";
import {
  imageUrl,
  money,
  pageNumber,
  read,
  type Detail,
  type Listing,
  type Page,
  type Shop,
} from "./catalog";

type Props = {
  root: string;
  route: string;
  shopId?: string;
  productId?: string;
  query: URLSearchParams;
  q: string;
};

export async function Discovery({
  root,
  route,
  shopId,
  productId,
  query,
  q,
}: Props) {
  const en = root === "/en";
  const stock = (available: boolean) =>
    available
      ? en
        ? "In stock"
        : "Còn hàng"
      : en
        ? "Out of stock"
        : "Hết hàng";
  const photo = (url: string | null | undefined, alt = "") =>
    imageUrl(url) ? (
      <img src={imageUrl(url)} alt={alt} />
    ) : (
      <span>{en ? "No image" : "Chưa có ảnh"}</span>
    );
  const unavailable = (
    <>
      <h1>
        {en
          ? "Catalog temporarily unavailable"
          : "Tạm thời không tải được dữ liệu"}
      </h1>
      <a className="button" href={"?" + query}>
        {en ? "Try again" : "Thử lại"}
      </a>
    </>
  );
  if (productId) {
    const data = await read<Detail>(
      "shops/" + shopId + "/products/" + productId,
    );
    if (!data) return unavailable;
    const { name, description, shop, gallery, variants } = data;
    const selected = query.has("sku")
      ? variants.find((v) => v.id === query.get("sku"))
      : variants[0];
    const index = query.has("photo")
      ? Number(query.get("photo"))
      : selected?.imageIndex;
    const active = index != null && gallery[index] ? index : 0;
    return (
      <article className="product">
        <div>
          <div className="stage">{photo(gallery[active], name)}</div>
          {gallery.length > 1 && (
            <div className="thumbs">
              {gallery.map((src, i) => (
                <a
                  key={i}
                  href={"?photo=" + i + (selected ? "&sku=" + selected.id : "")}
                  aria-label={(en ? "Image " : "Ảnh ") + (i + 1)}
                  aria-current={active === i}
                >
                  {photo(src)}
                </a>
              ))}
            </div>
          )}
        </div>
        <div>
          <a href={root + "/shops/" + shop.id}>{shop.name} ↗</a>
          <h1>{name}</h1>
          {selected ? (
            <>
              <strong>{money(selected.price, en)}</strong>
              <p>{stock(selected.available)}</p>
            </>
          ) : (
            <p>{en ? "Variant unavailable" : "Phiên bản không còn khả dụng"}</p>
          )}
          <h2>{en ? "Variants" : "Phiên bản"}</h2>
          <div className="choices">
            {variants.map((v) => (
              <a key={v.id} href={"?sku=" + v.id} aria-current={v === selected}>
                {v.label ?? (en ? "Standard" : "Tiêu chuẩn")} ·{" "}
                {stock(v.available)}
              </a>
            ))}
          </div>
          {selected && (
            <AddToCart
              key={selected.id}
              shop={shop.id}
              productId={productId.toLowerCase()}
              skuId={selected.id}
              available={selected.available}
            />
          )}
          <p className="description">{description}</p>
        </div>
      </article>
    );
  }
  const page = pageNumber(query.get("page") ?? "");
  const inStock = query.get("inStock") === "true";
  const filters = (n: number, stockOnly = inStock) => {
    const params = new URLSearchParams();
    if (q) params.set("q", q);
    if (stockOnly) params.set("inStock", "true");
    if (n) params.set("page", String(n));
    return "?" + params;
  };
  const pager = (hasNext: boolean) => (
    <div className="row">
      {page > 0 && (
        <a href={filters(page - 1)}>← {en ? "Previous" : "Trang trước"}</a>
      )}
      {hasNext && <a href={filters(page + 1)}>{en ? "Next" : "Trang sau"} →</a>}
    </div>
  );
  const empty = <p>{en ? "No results" : "Không có kết quả"}</p>;
  if (route === "shops" && !shopId) {
    const shops = await read<Page<Shop>>("shops?page=" + page);
    if (!shops) return unavailable;
    return (
      <>
        <h1>{en ? "Shops" : "Cửa hàng"}</h1>
        {shops.items.length === 0 ? (
          empty
        ) : (
          <div className="grid">
            {shops.items.map((shop) => (
              <a
                key={shop.id}
                className="seller"
                href={root + "/shops/" + shop.id}
              >
                {shop.name} ↗
              </a>
            ))}
          </div>
        )}
        {pager(shops.hasNext)}
      </>
    );
  }
  const params = new URLSearchParams(filters(page));
  if (shopId) params.set("shopId", shopId);
  const data = await read<Listing>("products?" + params);
  if (!data) return unavailable;
  const { shop, products } = data;
  return (
    <>
      {shop && <a href={root + "/shops"}>← {en ? "Shops" : "Cửa hàng"}</a>}
      <h1>
        {shop?.name ?? (en ? "Products" : "Sản phẩm")}
        {q && " “" + q + "”"}
      </h1>
      <p className="description">{shop?.description}</p>
      <div className="choices">
        <a href={filters(0, false)} aria-current={!inStock}>
          {en ? "All" : "Tất cả"}
        </a>
        <a href={filters(0, true)} aria-current={inStock}>
          {stock(true)}
        </a>
      </div>
      {!products.items.length ? (
        <>
          {empty}
          {(shop || q || inStock) && (
            <a className="button" href={root + "/products"}>
              {en ? "All products" : "Tất cả sản phẩm"}
            </a>
          )}
        </>
      ) : (
        <div className="grid">
          {products.items.map((p) => (
            <a
              key={p.id}
              className="tile"
              href={root + "/shops/" + p.shopId + "/products/" + p.id}
            >
              <div className="stage">{photo(p.cover)}</div>
              <small>{p.shopName}</small>
              <b>{p.name}</b>
              <span>
                {p.price != null
                  ? (en ? "From " : "Từ ") + money(p.price, en)
                  : en
                    ? "Price unavailable"
                    : "Chưa có giá"}
              </span>
              <small>{stock(p.available)}</small>
            </a>
          ))}
        </div>
      )}
      {pager(products.hasNext)}
    </>
  );
}
