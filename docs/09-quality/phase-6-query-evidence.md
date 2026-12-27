# After-sales query evidence

Local PostgreSQL 18.6, fresh V1–V13, 27 December 2026. Reused the synthetic [P5 distribution](phase-5-query-evidence.md) of 10,000 orders across five Shops. Seeded one active case per shipped/delivered order, marking positive even-numbered deliveries received, plus one cancelled attempt per shipped order. There were 3,914 open, 2,610 received and 1,305 cancelled cases. The largest Shop had 2,346 / 1,566 / 781 respectively. Added 5,531 positive effects to the 37,778 P5 effects and 500 initial adjustments. Query-only fixture with placeholder JSON, independent of transaction correctness tests.

After ANALYZE, ran EXPLAIN (ANALYZE, BUFFERS) with the following SQL shape. The page probe selected the complete case row, slightly wider than the application projection.

```sql
SELECT count(*) FROM after_sales_cases c WHERE c.shop_id=:shop AND <filter>;
SELECT c.*,o.recipient_name FROM after_sales_cases c
JOIN orders o ON o.shop_id=c.shop_id AND o.id=c.order_id
WHERE c.shop_id=:shop AND <filter>
ORDER BY c.created_at DESC,c.case_id ASC LIMIT 20 OFFSET 0;
```

| Largest Shop predicate | Count path / ms | Page path / ms |
|---|---|---|
| All | sequential 1.106 | after_sales_recent 0.231 |
| state = RECEIVED, updated_at ASC | sequential 1.208 | sequential + sort 2.216 |
| kind = CUSTOMER_RETURN, June 2026 UTC half-open, offset 40 | bitmap recent 0.141 | recent 0.330 |
| case_id = md5('return10')::uuid | index only 0.068 | scoped case index 0.042 |
| order_id = md5('o10')::uuid | index only 0.185 | scoped case index 0.210 |

The recent index supports the default order and date bounds. The active-only unique index cannot serve cancelled history. At this scale an extra updated-time or all-attempts order index did not look warranted. Recheck under production skew. Single local observations do not establish latency targets.

For SKU md5('k100')::uuid in Shop md5('s1')::uuid the following narrower activity probe took 1.492 ms. PostgreSQL used the SKU/version indexes for all three streams (index scan on adjustments and bitmap scans on both event streams).

```sql
SELECT * FROM (
 SELECT version_after,quantity_before,quantity_after FROM inventory_adjustments WHERE shop_id=:shop AND sku_id=:sku
 UNION ALL SELECT version_after,quantity_before,quantity_after FROM inventory_order_events WHERE shop_id=:shop AND sku_id=:sku
 UNION ALL SELECT version_after,quantity_before,quantity_after FROM inventory_return_events WHERE shop_id=:shop AND sku_id=:sku
) u ORDER BY version_after DESC LIMIT 20;
```
