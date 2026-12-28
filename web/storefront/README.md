# Storefront · Product discovery

This Next.js App Router application renders Vietnamese and English pages on the server. Use Node 24 and pnpm 12.9.1 in `web/storefront`.

```powershell
pnpm install --frozen-lockfile
pnpm dev
```

Open [Nếp](http://localhost:3100/vi) or [Products](http://localhost:3100/en/products). Start [Ecommerce](../../services/ecommerce/README.md) and the separate [Storefront BFF](../../services/storefront-bff/README.md) for discovery. Set server-only `STOREFRONT_BFF_URL` in the shell or .env.local if its origin differs from http://127.0.0.1:8182. No Identity session or owner token is required. Without the BFF or Ecommerce the editorial routes work and catalog routes offer retry.

Run `pnpm build`, then `pnpm test` for HTTP checks against the production build with a local fixture API. Run `pnpm format:check` for formatting and `pnpm start` to serve the production build. Tests use temporary ports.

## Discovery

The [public contract](../../contracts/openapi/storefront.yaml) is shared by the BFF and Ecommerce. Server components only call the BFF at /api/storefront with no shared cache, redirects or browser credentials. Search matches Product and Shop names literally, ignoring case. The stock filter and paging are URL state. Use /vi/shops/{shopId}/products/{productId} with optional sku and photo parameters. A removed SKU leaves no selected price until another valid variant is chosen. Public previews use res.cloudinary.com. A price and availability are observations at read time. Selection does not hold stock.

The home, room and category features are editorial samples in content.ts. Category links submit text searches and do not assert master-data membership. See [product decisions](PRODUCT.md) and [design](DESIGN.md).

## COD checkout and recovery

Open `/{lang}/shops/{shopId}/checkout` from a reviewed account cart. A failed price or stock check requires review. After a timeout, check the placement receipt before explicitly retrying the exact same request. A missing receipt can mean the write is still running. Recover from `/{lang}/orders` if the tab or its key was lost. Current Order state can differ from the original receipt.

The one unresolved request, including recipient details, may occupy up to 32 KiB in tab sessionStorage. Without storage, recovery by command lasts only in memory. Success, rejection, sign-out and account changes clear the attempt. Cleanup on expiry is best effort. Browser restoration and XSS can expose tab data. Review shared-device privacy before deployment. Keep request bodies and credentials out of logs.

## Cart and sign-in

Visit /vi/cart or /en/shops/{shopId}/cart. Use localhost consistently in development. Set STOREFRONT_PUBLIC_ORIGIN and IDENTITY_ISSUER to match the [BFF](../../services/storefront-bff/README.md) at build and runtime. Next.js proxies the explicit Cart, Order, session and OAuth routes, validates redirects and forwards only the Storefront session cookie. Keep Redis credentials and the client secret out of Next.js.

[Cart ownership and recovery](../../docs/03-architecture/ecommerce-cart.md) describe what survives a reload. Browser storage and Web Locks are required for persistent guest intent. Memory-only mode cannot recover after full navigation. Test with two tabs, refresh after a dropped import response, then sign out before switching accounts.

## Search engines

Keep the local preview noindex and nofollow. Before indexing real public pages provide localized canonical URLs, alternate language links, descriptions and sitemap entries for visible entities only. Keep filtered searches and all session, cart, checkout and order surfaces out of the index. Recheck visibility before responding or serving cached HTML. Never share caches for private pages.

## Sample photography

Local JPEGs from [Unsplash](https://unsplash.com/license). Replace with approved catalog assets before launch.

- [home.jpg](https://images.unsplash.com/photo-1600210492486-724fe5c67fb0)
- [chair.jpg](https://images.unsplash.com/photo-1567538096630-e0c55bd6374c)
- [ceramic.jpg](https://images.unsplash.com/photo-1578749556568-bc2c40e68b61)
- [plant.jpg](https://images.unsplash.com/photo-1485955900006-10f4d324d411)
- [lamp.jpg](https://images.unsplash.com/photo-1507473885765-e6ed057f782c)
- [living.jpg](https://images.unsplash.com/photo-1600607687920-4e2a09cf159d)
- [linen.jpg](https://images.unsplash.com/photo-1583847268964-b28dc8f51f92)
