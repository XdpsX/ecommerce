# Phase 5 query evidence

On 2026-12-27 a disposable PostgreSQL 18.6 container ran the Ecommerce V1–V12 migration SQL in version order. After loading synthetic rows and running `ANALYZE`, we used `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` on SQL transcribed from [OrderRepository](../../services/ecommerce/src/main/java/com/ecommerce/api/order/repository/OrderRepository.java) and [InventoryQueryRepository](../../services/ecommerce/src/main/java/com/ecommerce/api/inventory/repository/InventoryQueryRepository.java). Parameters were fixed literals. Measurements exclude HTTP, JVM, planning time and concurrent load. These are single observations of query plans, with no latency threshold.

## Workload

Five Shops shared 10,000 interleaved orders. One Shop had 6,000, the others 1,000 each. Orders arrived every 45 minutes from January 2026. There were 1,304 PLACED, 870 CONFIRMED, 1,305 SHIPPED, 5,219 DELIVERED and 1,302 CANCELLED orders. The fixture contained 30,439 commands and 21,191 lines, with 1, 2, 5 or 10 lines per order, 1–3 units per line and whole-VND prices from 0 to 960,000. The 500 SKUs had one manual opening receipt each and 37,778 Order effects in total. A frequently used SKU had 2,675 combined activity rows.

## Baseline with constraint indexes

All list queries use the largest Shop unless specified, page size 20 and ascending UUID tie-breakers. First pages use offset 0. Times are execution milliseconds. Rows show matches and rows removed by filters at scan nodes, before sorting or limiting. Buffer figures are root shared hits. Baseline shared reads and temporary writes were zero. Sort sizes are KiB. No sort spilled.

| Query | Scan | Matched / removed | Sort | Hits | ms |
| --- | --- | ---: | --- | ---: | ---: |
| Order count | index only | 6000 / 0 | none | 48 | 1.307 |
| Newest | sequential | 6000 / 4000 | top-N 30 | 277 | 6.578 |
| Newest, offset 5900 | sequential | 6000 / 4000 | quicksort 989 | 271 | 5.001 |
| Highest total | sequential | 6000 / 4000 | top-N 29 | 274 | 6.799 |
| Lowest total, offset 5900 | sequential | 6000 / 4000 | quicksort 989 | 271 | 7.790 |
| PLACED before Sep 1, count | sequential | 611 / 9389 | none | 271 | 1.571 |
| Same, oldest | sequential | 611 / 9389 | top-N 27 | 271 | 1.923 |
| CONFIRMED and UNCOLLECTED, May 1 inclusive to Sep 1 exclusive, count | sequential | 206 / 9794 | none | 271 | 2.303 |
| Same, oldest | sequential | 206 / 9794 | top-N 27 | 271 | 1.522 |
| COLLECTED count | sequential | 3131 / 6869 | none | 271 | 1.427 |
| Same, highest total | sequential | 3131 / 6869 | top-N 29 | 271 | 2.652 |
| Recipient contains `recipient 42`, case insensitive, count | sequential | 132 / 9868 | none | 271 | 8.994 |
| Same, newest | sequential | 132 / 9868 | top-N 30 | 271 | 7.796 |
| Exact UUID count | index only | 1 / 0 | none | 3 | 0.037 |
| Exact UUID page | index | 1 / 0 | quicksort 25 | 3 | 0.046 |
| Smaller Shop count | index only | 1000 / 0 | none | 11 | 0.225 |
| Smaller Shop, newest | bitmap heap | 1000 / 0 | top-N 30 | 281 | 5.699 |
| Delivered order header | index | 1 / 0 | none | 3 | 0.017 |
| Lines by position | index | 10 / 0 | none | 5 | 0.067 |
| Timeline by version | index | 4 / 0 | none | 4 | 0.079 |
| Exact PLACE receipt | index | 1 / 0 | none | 4 | 0.038 |
| Combined activity count | index + bitmap heap | 2675 / 0 | none | 70 | 2.216 |
| Activity by descending version | index + bitmap heap | 2675 / 0 | top-N 30 | 73 | 1.687 |
| Same, offset 2600 | index + bitmap heap | 2675 / 0 | quicksort 452 | 70 | 1.977 |

## Index trial

Two B-tree indexes on `orders` were tested together in a transaction and rolled back after measurement. The default page used `(shop_id, created_at DESC, id ASC)`. Oldest waiting pages used `(shop_id, status, created_at, id)`. Each of the following pages returned 20 rows through an index scan with no sort or shared reads.

| Page | Scanned / removed | Hits | ms |
| --- | ---: | ---: | ---: |
| Newest | 20 / 0 | 4 | 0.053 |
| Smaller Shop, newest | 20 / 0 | 8 | 0.033 |
| PLACED, oldest | 20 / 0 | 8 | 0.043 |
| CONFIRMED, oldest | 20 / 0 | 10 | 0.066 |
| Recipient search, newest | 637 / 617 | 36 | 0.514 |

Both indexes substantially reduced first-page work. The PLACED count used an index-only scan with 1 hit and 7 reads in 0.307 ms. The CONFIRMED count used a bitmap heap scan with 96 hits and 3 reads in 0.327 ms. A separate trial restricting the status index to PLACED and CONFIRMED had similar first-page hits (8 and 10). A full status index also supports parameterized status predicates without relying on a partial-index predicate match.

Deep offsets, total sorting and substring counts remain sensitive to growth. The newest page at offset 5900 still used 271 hits and a 989 KiB sort, and the recipient count still scanned 10,000 rows. Execution times varied between runs even for unchanged plans. Recheck these paths with observed Shop sizes, query frequency and prepared-statement plans before adding more indexes. The fixture does not measure write overhead or predict production throughput.
