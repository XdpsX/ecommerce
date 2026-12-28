import { before, after, test } from "node:test";
import assert from "node:assert/strict";
import { createServer } from "node:http";
import { once } from "node:events";
import next from "next";

const id = "af349047-3bba-456d-8c9b-7df370d64020";
const product = "ef349047-3bba-456d-8c9b-7df370d64020";
const path = "/shops/" + id + "/products/" + product;
const shop = { id, name: "Gốm Lam", description: null };
const gallery = [
  "https://res.cloudinary.com/demo/one.jpg",
  "https://res.cloudinary.com/demo/two.jpg",
];
const api = createServer((req, res) => {
  const url = new URL(req.url, "http://localhost");
  if (url.pathname === "/api/storefront/session") {
    res.setHeader("set-cookie", ["STOREFRONT_SESSION=s; HttpOnly", "OTHER=x"]);
    res.setHeader("content-type", "application/json");
    return res.end(
      JSON.stringify({
        cookie: req.headers.cookie,
        bearer: req.headers.authorization,
        forged: req.headers["x-forwarded-user"],
      }),
    );
  }
  if (url.pathname === "/oauth2/authorization/storefront")
    return res.writeHead(302, { location: "https://example.org/" }).end();
  if (
    (url.pathname.endsWith("/cart") && req.method === "PUT") ||
    url.pathname.startsWith("/api/storefront/customer/shops/" + id + "/orders")
  ) {
    res.setHeader("content-type", "application/problem+json");
    return res.writeHead(409).end(
      JSON.stringify({
        subject: req.headers["x-storefront-subject"],
        csrf: req.headers["x-csrf-token"],
      }),
    );
  }
  if (req.headers.cookie || req.headers.authorization)
    return res.writeHead(403).end();
  if (url.pathname === "/api/storefront" + path)
    return res.end(
      JSON.stringify({
        shop,
        name: "Bình",
        gallery,
        description: "<script>alert(1)</script>",
        variants: [
          {
            id: "red",
            label: "Red",
            price: "0",
            available: true,
            imageIndex: 0,
          },
          {
            id: "blue",
            label: "Blue",
            price: "123456",
            available: false,
            imageIndex: 1,
          },
        ],
      }),
    );
  if (
    url.pathname === "/api/storefront/products" &&
    url.searchParams.get("q") === "Lam" &&
    url.searchParams.get("inStock") === "true"
  )
    return res.end(
      JSON.stringify({
        shop: null,
        products: {
          items: [
            {
              id: product,
              shopId: id,
              shopName: shop.name,
              name: "Bình",
              cover: null,
              price: "0",
              available: true,
            },
          ],
          hasNext: true,
        },
      }),
    );
  res.writeHead(url.pathname === "/api/storefront/shops" ? 503 : 404).end();
});
const app = next({ dev: false });
const web = createServer(app.getRequestHandler());
async function listen(server) {
  server.listen(0, "127.0.0.1");
  await once(server, "listening");
  return "http://127.0.0.1:" + server.address().port;
}
let origin;
before(async () => {
  process.env.STOREFRONT_BFF_URL = await listen(api);
  await app.prepare();
  origin = await listen(web);
});
after(async () => {
  web.close();
  api.close();
  await app.close();
});
async function page(path, status = 200) {
  const r = await fetch(origin + path, {
    headers: { cookie: "example=private", authorization: "Bearer test" },
  });
  assert.equal(r.status, status);
  return (await r.text()).split("</main>")[0];
}
test("Vietnamese and English home, deep links and empty routes", async () => {
  for (const lang of ["/vi", "/en"]) {
    assert.match(await page(lang), /noindex/);
    assert.match(await page(lang + "/rooms/home"), /categories\/chair/);
    await page(lang + "/shops/missing", 404);
    await page(lang + path.replace(id, product), 404);
  }
  assert.match(await page("/en/shops"), /Try again/);
});
test("public search retains stock filter during paging and links to scoped detail", async () => {
  const body = await page("/vi/search?q=Lam&inStock=true");
  assert.ok(body.includes("/vi" + path));
  assert.match(body, /q=Lam&amp;inStock=true&amp;page=1/);
});
test("SKU selection keeps exact price, availability, image and locale link together", async () => {
  const html = await page("/en" + path + "?sku=blue");
  assert.match(html, /123,456/);
  assert.match(html, /<p>Out of stock/);
  assert.ok(html.includes("/vi" + path + "?sku=blue"));
  assert.match(html, /class="stage"><img[^>]+two.jpg/);
  assert.doesNotMatch(html, /<script>alert/);
  assert.match(
    await page("/en" + path + "?sku=removed"),
    /Variant unavailable/,
  );
  assert.match(await page("/en" + path), /<strong>₫0<\/strong>/);
});

test("cart pages retain shop, language and metadata", async () => {
  const path = "/shops/" + id + "/cart";
  for (const locale of ["/vi", "/en"]) {
    for (const suffix of [path, "/cart"]) {
      const html = await page(locale + suffix);
      assert.match(html, /noindex/);
      assert.match(html, /<title>(Cart|Giỏ hàng)/);
      assert.ok(html.includes((locale === "/vi" ? "/en" : "/vi") + suffix));
    }
    await page(locale + "/shops/bad/cart", 404);
    await page(locale + "/cart/other", 404);
  }
});
test("only trusted navigation and session data can cross the proxy", async () => {
  const cartPage = await fetch(origin + "/vi/cart");
  assert.equal(cartPage.headers.get("referrer-policy"), "same-origin");
  assert.match(cartPage.headers.get("cache-control") ?? "", /no-store/);
  const r = await fetch(origin + "/api/storefront/session", {
    headers: {
      cookie: "OTHER=secret; STOREFRONT_SESSION=s",
      authorization: "Bearer no",
      "x-forwarded-user": "no",
    },
  });
  assert.deepEqual(await r.json(), { cookie: "STOREFRONT_SESSION=s" });
  assert.match(r.headers.get("cache-control"), /no-store/);
  assert.deepEqual(r.headers.getSetCookie(), [
    "STOREFRONT_SESSION=s; HttpOnly",
  ]);
  for (const [path, status] of [
    ["/api/storefront/customer/admin", 404],
    ["/oauth2/authorization/storefront?returnTo=https://evil.example", 400],
    ["/oauth2/authorization/storefront", 502],
  ]) {
    assert.equal(
      (await fetch(origin + path, { redirect: "manual" })).status,
      status,
    );
  }
  const put = (from, body) =>
    fetch(origin + "/api/storefront/customer/shops/" + id + "/cart", {
      method: "PUT",
      headers: {
        origin: from,
        "content-type": "application/json",
        "x-storefront-subject": id,
        "x-csrf-token": "secret",
      },
      body,
    });
  assert.equal((await put("https://evil.example", "{}")).status, 403);
  const trusted =
    process.env.STOREFRONT_PUBLIC_ORIGIN ?? "http://localhost:3100";
  assert.equal((await put(trusted, "x".repeat(32769))).status, 413);
  const conflict = await put(trusted, "{}");
  assert.equal(conflict.status, 409);
  assert.deepEqual(await conflict.json(), { subject: id, csrf: "secret" });
});

test("private checkout and order routes preserve locale and restrict relay operations", async () => {
  const shop = "/shops/" + id;
  for (const lang of ["/en", "/vi"]) {
    for (const route of [
      shop + "/checkout",
      "/orders",
      shop + "/orders/" + product,
    ]) {
      const html = await page(lang + route);
      assert.match(html, /noindex/);
      assert.ok(html.includes((lang === "/vi" ? "/en" : "/vi") + route));
    }
    await page(lang + shop + "/orders/bad", 404);
    await page(lang + "/shops/bad/checkout", 404);
  }
  const base = origin + "/api/storefront/customer" + shop + "/orders";
  const headers = {
    origin: process.env.STOREFRONT_PUBLIC_ORIGIN ?? "http://localhost:3100",
    "content-type": "application/json",
    "x-storefront-subject": id,
    "x-csrf-token": "secret",
  };
  const r = await fetch(base, { method: "POST", headers, body: "{}" });
  assert.equal(r.status, 409);
  assert.deepEqual(await r.json(), { subject: id, csrf: "secret" });
  for (const suffix of ["", "/placement"]) {
    const detail = base + "/" + product + suffix;
    assert.equal((await fetch(detail, { headers })).status, 409);
    assert.equal(
      (await fetch(detail, { headers, method: "POST", body: "{}" })).status,
      404,
    );
  }
});
