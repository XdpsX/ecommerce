const id = "[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}";
const customer = "/api/storefront/customer/shops/" + id + "/cart";
const login = "/oauth2/authorization/storefront";
const callback = "/login/oauth2/code/storefront";
const logout = "/api/storefront/logout";
const loggedOut = "/bff/storefront/logout/callback";
const destination = new RegExp(
  "^/(vi|en)/(cart|orders|shops/" + id + "/(cart|checkout|orders/" + id + "))$",
);
const orders = "/api/storefront/customer/shops/" + id + "/orders";
const routes: [string, RegExp, string[]][] = [
  ["GET", /^\/api\/storefront\/session$/, []],
  ["GET", /^\/api\/storefront\/customer\/carts$/, ["page"]],
  ["GET", /^\/api\/storefront\/customer\/orders$/, ["page"]],
  ["POST", new RegExp("^" + orders + "$"), []],
  ["GET", new RegExp("^" + orders + "/" + id + "(/placement)?$"), []],
  ["GET", new RegExp("^" + customer + "(/imports/" + id + ")?$"), []],
  ["PUT", new RegExp("^" + customer + "$"), []],
  ["POST", new RegExp("^" + customer + "/imports$"), []],
  ["POST", new RegExp("^/api/storefront/shops/" + id + "/cart/quote$"), []],
  ["POST", new RegExp("^" + logout + "$"), []],
  ["GET", new RegExp("^" + login + "$"), ["returnTo"]],
  [
    "GET",
    new RegExp("^" + callback + "$"),
    [
      "code",
      "state",
      "iss",
      "error",
      "error_description",
      "error_uri",
      "session_state",
    ],
  ],
  ["GET", new RegExp("^" + loggedOut + "$"), ["state"]],
];
const privateHeaders = {
  "cache-control": "private, no-store",
  "x-robots-tag": "noindex",
};
function fail(status: number) {
  return new Response(null, { status, headers: privateHeaders });
}

async function bounded(request: Request, limit: number) {
  const reader = request.body?.getReader();
  if (!reader) return null;
  const bytes = new Uint8Array(limit);
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) return bytes.slice(0, size);
    if (size + value.length > limit) {
      void reader.cancel();
      return null;
    }
    bytes.set(value, size);
    size += value.length;
  }
}

export async function proxy(request: Request) {
  const { pathname: path, searchParams: query } = new URL(request.url);
  const { method } = request;
  const route = routes.find(([m, re]) => method === m && re.test(path));
  if (!route) return fail(404);
  for (const key of query.keys()) {
    if (!route[2].includes(key) || query.getAll(key).length !== 1)
      return fail(400);
  }
  if (query.has("returnTo") && !destination.test(query.get("returnTo")!))
    return fail(400);
  const origin = new URL(
    process.env.STOREFRONT_PUBLIC_ORIGIN ?? "http://localhost:3100",
  ).origin;
  const issuer = new URL(process.env.IDENTITY_ISSUER ?? "http://localhost:9000")
    .origin;
  const upstream = new URL(
    process.env.STOREFRONT_BFF_URL ?? "http://127.0.0.1:8182",
  ).origin;
  const headers = new Headers();
  const cookie = request.headers
    .get("cookie")
    ?.split(/;\s*/)
    .find((c) => c.startsWith("STOREFRONT_SESSION="));
  if (cookie && !path.endsWith("/quote")) headers.set("cookie", cookie);
  const subject = request.headers.get("x-storefront-subject");
  if (subject && path.startsWith("/api/storefront/customer/"))
    headers.set("x-storefront-subject", subject);
  let body;
  if (method !== "GET") {
    if (request.headers.get("origin") !== origin) return fail(403);
    headers.set("origin", origin);
    const type =
      path === logout
        ? "application/x-www-form-urlencoded"
        : "application/json";
    if (request.headers.get("content-type")?.split(";")[0] !== type)
      return fail(415);
    headers.set("content-type", type);
    const csrf = request.headers.get("x-csrf-token");
    if (csrf) headers.set("x-csrf-token", csrf);
    body = await bounded(request, 32768);
    if (!body) return fail(413);
  }
  try {
    const result = await fetch(
      upstream + path + (query.size ? "?" + query : ""),
      {
        method,
        headers,
        body,
        redirect: "manual",
        cache: "no-store",
        signal: AbortSignal.timeout(10000),
      },
    );
    const out = new Headers(privateHeaders);
    for (const value of result.headers.getSetCookie())
      if (value.startsWith("STOREFRONT_SESSION="))
        out.append("set-cookie", value);
    const redirect = result.headers.get("location");
    if (redirect) {
      const target = new URL(redirect, origin);
      const local =
        target.origin === origin && destination.test(target.pathname);
      const approved =
        target.origin === issuer &&
        ((path === login && target.pathname === "/oauth2/authorize") ||
          (path === logout && target.pathname === "/connect/logout"));
      if (
        !approved &&
        !(local && [login, callback, logout, loggedOut].includes(path))
      )
        return fail(502);
      out.set("location", target.href);
      return new Response(null, { headers: out, status: 303 });
    }
    const type = result.headers.get("content-type");
    if (
      type?.startsWith("application/json") ||
      type?.startsWith("application/problem+json")
    )
      out.set("content-type", type);
    return new Response(out.has("content-type") ? result.body : null, {
      status: result.status,
      headers: out,
    });
  } catch {
    return fail(502);
  }
}
