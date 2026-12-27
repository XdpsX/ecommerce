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
