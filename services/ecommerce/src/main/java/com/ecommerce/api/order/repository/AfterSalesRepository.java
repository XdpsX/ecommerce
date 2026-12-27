package com.ecommerce.api.order.repository;

import static com.ecommerce.api.generated.jooq.tables.AfterSalesCases.AFTER_SALES_CASES;
import static com.ecommerce.api.generated.jooq.tables.AfterSalesCommands.AFTER_SALES_COMMANDS;
import static com.ecommerce.api.generated.jooq.tables.AfterSalesInspections.AFTER_SALES_INSPECTIONS;
import static com.ecommerce.api.generated.jooq.tables.OrderLines.ORDER_LINES;
import static com.ecommerce.api.generated.jooq.tables.Orders.ORDERS;
import static com.ecommerce.api.order.exception.AfterSalesError.AFTER_SALES_COLLECTION_CONFLICT;
import static com.ecommerce.api.order.exception.AfterSalesError.AFTER_SALES_COMMAND_CONFLICT;
import static com.ecommerce.api.order.exception.AfterSalesError.AFTER_SALES_NOT_FOUND;
import static java.time.ZoneOffset.UTC;

import java.math.BigInteger;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.order.dto.AfterSalesListQuery;
import com.ecommerce.api.order.dto.AfterSalesView.Action;
import com.ecommerce.api.order.dto.AfterSalesView.Kind;
import com.ecommerce.api.order.dto.AfterSalesView.Receipt;
import com.ecommerce.api.order.dto.AfterSalesView.State;
import com.ecommerce.api.order.dto.AfterSalesView.Summary;
import com.ecommerce.api.order.dto.OrderView;
import com.ecommerce.api.order.dto.OrderView.Detail;
import com.ecommerce.api.order.dto.OrderView.Status;
import com.ecommerce.api.shared.error.BusinessException;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class AfterSalesRepository {
    private final DSLContext dsl;
    private final JsonMapper json;

    public record Current(Kind kind, State state, long version, UUID evidenceId, String total, String currency) {}

    public boolean blocksDelivery(UUID shop, UUID order) {
        var c = AFTER_SALES_CASES;
        return dsl.fetchExists(c, c.SHOP_ID.eq(shop).and(c.ORDER_ID.eq(order)).and(c.STATE.ne("CANCELLED")));
    }

    public UUID orderId(UUID shop, UUID id) {
        var c = AFTER_SALES_CASES;
        return dsl.select(c.ORDER_ID)
                .from(c)
                .where(c.SHOP_ID.eq(shop), c.CASE_ID.eq(id))
                .fetchOptional(c.ORDER_ID)
                .orElseThrow(() -> new BusinessException(AFTER_SALES_NOT_FOUND));
    }

    public Current lock(UUID shop, UUID id) {
        var c = AFTER_SALES_CASES;
        return dsl.selectFrom(c)
                .where(c.SHOP_ID.eq(shop), c.CASE_ID.eq(id))
                .forUpdate()
                .fetchSingle(r -> new Current(
                        Kind.valueOf(r.getKind()),
                        State.valueOf(r.getState()),
                        r.getVersion(),
                        r.getEvidenceId(),
                        r.getTotal().toString(),
                        r.getCurrency()));
    }

    public UUID evidence(UUID shop, Detail order) {
        var proof = order.timeline().stream()
                .filter(r -> r.resultingVersion() == order.version()
                        && r.status() == order.status()
                        && r.paymentStatus() == order.paymentStatus()
                        && r.actorId().equals(order.updatedBy())
                        && r.createdAt().equals(order.updatedAt())
                        && r.action()
                                == (order.status() == Status.SHIPPED
                                        ? OrderView.Action.SHIP
                                        : OrderView.Action.DELIVER))
                .findFirst();
        if (proof.isEmpty()
                || order.lines().isEmpty()
                || !order.lines().stream()
                        .map(l -> new BigInteger(l.lineTotal()))
                        .reduce(BigInteger.ZERO, BigInteger::add)
                        .toString()
                        .equals(order.total())
                || order.status() == Status.SHIPPED
                        && order.timeline().stream().anyMatch(r -> r.status() == Status.DELIVERED)
                || dsl.fetchOne("""
 SELECT count(*) FROM inventory_order_allocations a JOIN order_lines l USING(shop_id,order_id,sku_id)
 WHERE a.shop_id=? AND a.order_id=? AND a.state='CONSUMED' AND a.quantity=l.quantity
 """, shop, order.orderId()).get(0, Integer.class)
                        != order.lines().size()) throw new BusinessException(AFTER_SALES_COLLECTION_CONFLICT);
        return proof.get().commandId();
    }

    public void create(Receipt event, Detail order, UUID proof) {
        var c = AFTER_SALES_CASES;
        dsl.insertInto(c)
                .set(c.SHOP_ID, event.shopId())
                .set(c.ORDER_ID, event.orderId())
                .set(c.CASE_ID, event.caseId())
                .set(c.KIND, event.kind().name())
                .set(c.STATE, event.state().name())
                .set(c.VERSION, 0L)
                .set(c.EVIDENCE_ID, proof)
                .set(c.TOTAL, new BigInteger(order.total()))
                .set(c.CURRENCY, order.currency())
                .set(c.CREATED_AT, event.createdAt().atOffset(UTC))
                .set(c.UPDATED_AT, event.createdAt().atOffset(UTC))
                .execute();
    }

    public void append(Receipt event, Object input) {
        if (event.action() != Action.OPEN) {
            var c = AFTER_SALES_CASES;
            if (dsl.update(c)
                            .set(c.STATE, event.state().name())
                            .set(c.VERSION, event.resultingVersion())
                            .set(c.UPDATED_AT, event.createdAt().atOffset(UTC))
                            .where(
                                    c.SHOP_ID.eq(event.shopId()),
                                    c.CASE_ID.eq(event.caseId()),
                                    c.VERSION.eq(event.expectedVersion()))
                            .execute()
                    != 1) throw new IllegalStateException("Locked case changed");
        }
        var a = AFTER_SALES_COMMANDS;
        dsl.insertInto(a)
                .set(a.SHOP_ID, event.shopId())
                .set(a.CASE_ID, event.caseId())
                .set(a.ORDER_ID, event.orderId())
                .set(a.COMMAND_ID, event.commandId())
                .set(a.ACTION, event.action().name())
                .set(a.RESULTING_VERSION, event.resultingVersion())
                .set(a.PAYLOAD, encoded(input))
                .set(a.RECEIPT, encoded(event))
                .execute();
    }

    private JSONB encoded(Object value) {
        return JSONB.valueOf(json.writeValueAsString(value));
    }

    public Optional<Receipt> replay(UUID shop, UUID order, UUID id, UUID command, Action action, Object input) {
        var a = AFTER_SALES_COMMANDS;
        return dsl.selectFrom(a)
                .where(a.SHOP_ID.eq(shop), a.COMMAND_ID.eq(command))
                .fetchOptional()
                .map(r -> {
                    if (!id.equals(r.getCaseId())
                            || !order.equals(r.getOrderId())
                            || !action.name().equals(r.getAction())
                            || !json.readTree(r.getPayload().data())
                                    .equals(json.readTree(encoded(input).data())))
                        throw new BusinessException(AFTER_SALES_COMMAND_CONFLICT);
                    return json.readValue(r.getReceipt().data(), Receipt.class);
                });
    }

    public static boolean duplicateIdentity(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql
                    && "23505".equals(sql.getSQLState())
                    && sql.getMessage() != null
                    && (sql.getMessage().contains("\"after_sales_cases_pk\"")
                            || sql.getMessage().contains("\"after_sales_commands_pk\""))) return true;
        }
        return false;
    }

    public Map<UUID, Integer> quantities(UUID shop, UUID order) {
        var l = ORDER_LINES;
        return dsl.select(l.SKU_ID, l.QUANTITY)
                .from(l)
                .where(l.SHOP_ID.eq(shop), l.ORDER_ID.eq(order))
                .fetchMap(l.SKU_ID, l.QUANTITY);
    }

    public void inspect(Receipt event) {
        var i = AFTER_SALES_INSPECTIONS;
        dsl.batchInsert(event.lines().stream()
                        .map(line -> {
                            var r = dsl.newRecord(i);
                            r.setShopId(event.shopId());
                            r.setOrderId(event.orderId());
                            r.setCaseId(event.caseId());
                            r.setCommandId(event.commandId());
                            r.setSkuId(line.skuId());
                            r.setReceivedQuantity(line.receivedQuantity());
                            r.setRestockQuantity(line.restockQuantity());
                            return r;
                        })
                        .toList())
                .execute();
    }

    public Receipt receipt(UUID shop, UUID id, UUID command) {
        var a = AFTER_SALES_COMMANDS;
        return dsl.select(a.RECEIPT)
                .from(a)
                .where(a.SHOP_ID.eq(shop), a.CASE_ID.eq(id), a.COMMAND_ID.eq(command))
                .fetchOptional(a.RECEIPT)
                .map(r -> json.readValue(r.data(), Receipt.class))
                .orElseThrow(() -> new BusinessException(AFTER_SALES_NOT_FOUND));
    }

    public Page<Summary> list(UUID shop, AfterSalesListQuery q) {
        var c = AFTER_SALES_CASES;
        var o = ORDERS;
        var where = c.SHOP_ID.eq(shop);
        if (q.state() != null) where = where.and(c.STATE.eq(q.state().name()));
        if (q.kind() != null) where = where.and(c.KIND.eq(q.kind().name()));
        if (q.caseId() != null) where = where.and(c.CASE_ID.eq(q.caseId()));
        if (q.orderId() != null) where = where.and(c.ORDER_ID.eq(q.orderId()));
        if (q.createdFrom() != null)
            where = where.and(c.CREATED_AT.ge(q.createdFrom().atOffset(UTC)));
        if (q.createdBefore() != null)
            where = where.and(c.CREATED_AT.lt(q.createdBefore().atOffset(UTC)));
        var page = PageRequest.of(q.page(), q.size());
        long count = dsl.fetchCount(c, where);
        var sort = "createdAt".equals(q.sort()) ? c.CREATED_AT : c.UPDATED_AT;
        var rows = dsl.select(
                        c.CASE_ID,
                        c.ORDER_ID,
                        c.KIND,
                        c.STATE,
                        c.VERSION,
                        c.CREATED_AT,
                        c.UPDATED_AT,
                        c.TOTAL,
                        c.CURRENCY,
                        o.RECIPIENT_NAME)
                .from(c)
                .join(o)
                .on(o.SHOP_ID.eq(c.SHOP_ID), o.ID.eq(c.ORDER_ID))
                .where(where)
                .orderBy("asc".equals(q.direction()) ? sort.asc() : sort.desc(), c.CASE_ID.asc())
                .limit(page.getPageSize())
                .offset(page.getOffset())
                .fetch(r -> new Summary(
                        r.get(c.CASE_ID),
                        r.get(c.ORDER_ID),
                        Kind.valueOf(r.get(c.KIND)),
                        State.valueOf(r.get(c.STATE)),
                        r.get(c.VERSION),
                        r.get(c.CREATED_AT).toInstant(),
                        r.get(c.UPDATED_AT).toInstant(),
                        r.get(c.TOTAL).toString(),
                        r.get(c.CURRENCY),
                        r.get(o.RECIPIENT_NAME)));
        return new PageImpl<>(rows, page, count);
    }

    public List<Receipt> timeline(UUID shop, UUID id) {
        var a = AFTER_SALES_COMMANDS;
        return dsl.select(a.RECEIPT)
                .from(a)
                .where(a.SHOP_ID.eq(shop), a.CASE_ID.eq(id))
                .orderBy(a.RESULTING_VERSION)
                .fetch(r -> json.readValue(r.value1().data(), Receipt.class));
    }
}
