# Storefront BFF

This independent Spring Boot WebFlux service handles anonymous product discovery for [Next.js](../../web/storefront/README.md). Start Ecommerce, then run these commands in services/storefront-bff with JDK 25.

```powershell
.\mvnw.cmd verify
.\mvnw.cmd spring-boot:run
```

The [discovery contract](../../contracts/openapi/storefront.yaml) has two server roots. Next.js calls /api/storefront on this service. The BFF rebuilds downstream GETs under /api/public on Ecommerce from explicit route parameters. Only the Shops directory, product listing and scoped product detail are exposed. Ecommerce owns visibility, public fields, price and availability.

The BFF reads STOREFRONT_BFF_PORT (default 8182) and STOREFRONT_ECOMMERCE_URI (default http://127.0.0.1:8080) from the process environment. Set STOREFRONT_BFF_URL in Next.js if the BFF origin changes. For example, if port 8080 is reserved on Windows, start Ecommerce on port 18180 with SERVER_PORT and point STOREFRONT_ECOMMERCE_URI at http://127.0.0.1:18180.

No browser credentials, arbitrary headers or upstream cookies are relayed. JSON responses are limited to 4 MiB and marked no-store. The BFF preserves upstream 400 and 404 statuses without forwarding error bodies. Other unsuccessful responses yield 502 and the four-second deadline yields 504. Customer sessions, writes and access to management endpoints are outside this service's current scope.
