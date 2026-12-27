package com.ecommerce.api.order.repository;

import static com.ecommerce.api.generated.jooq.tables.AfterSalesCases.AFTER_SALES_CASES;
import static com.ecommerce.api.generated.jooq.tables.OrderCommands.ORDER_COMMANDS;
import static com.ecommerce.api.generated.jooq.tables.OrderLines.ORDER_LINES;
import static com.ecommerce.api.generated.jooq.tables.Orders.ORDERS;
import static java.time.ZoneOffset.UTC;

import java.math.BigInteger;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.generated.jooq.tables.records.OrderCommandsRecord;
import com.ecommerce.api.order.dto.AfterSalesView.Disposition;
import com.ecommerce.api.order.dto.OrderInput.Item;
import com.ecommerce.api.order.dto.OrderInput.Placement;
import com.ecommerce.api.order.dto.OrderListQuery;
import com.ecommerce.api.order.dto.OrderView.Action;
import com.ecommerce.api.order.dto.OrderView.Detail;
import com.ecommerce.api.order.dto.OrderView.Line;
import com.ecommerce.api.order.dto.OrderView.Payment;
import com.ecommerce.api.order.dto.OrderView.Receipt;
import com.ecommerce.api.order.dto.OrderView.Status;
import com.ecommerce.api.order.dto.OrderView.Summary;
import com.ecommerce.api.order.exception.OrderError;
import com.ecommerce.api.product.dto.SaleSnapshot.Selection;
import com.ecommerce.api.shared.error.BusinessException;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class OrderRepository {
    private final DSLContext dsl;
    private final JsonMapper json;

    public record State(Status status, Payment payment, long version) {}

    public void setLocalWriteTimeouts() {
        dsl.execute("SET LOCAL lock_timeout = '2s'");
        dsl.execute("SET LOCAL statement_timeout = '10s'");
    }

    public Page<Summary> list(UUID shopId, OrderListQuery q) {
        var o = ORDERS;
        var where = o.SHOP_ID.eq(shopId);
        if (q.orderId() != null) where = where.and(o.ID.eq(q.orderId()));
        if (q.status() != null) where = where.and(o.STATUS.eq(q.status().name()));
        if (q.paymentStatus() != null)
            where = where.and(o.PAYMENT_STATUS.eq(q.paymentStatus().name()));
        if (q.q() != null) where = where.and(o.RECIPIENT_NAME.containsIgnoreCase(q.q()));
        if (q.createdFrom() != null)
            where = where.and(o.CREATED_AT.ge(q.createdFrom().atOffset(UTC)));
        if (q.createdBefore() != null)
            where = where.and(o.CREATED_AT.lt(q.createdBefore().atOffset(UTC)));
        Field<?> sort = "total".equals(q.sort()) ? o.TOTAL : o.CREATED_AT;
        var page = PageRequest.of(q.page(), q.size());
        long count = dsl.fetchCount(o, where);
        var c = AFTER_SALES_CASES;
        var rows = dsl.select(
                        c.CASE_ID,
                        c.KIND,
                        c.STATE,
                        c.VERSION,
                        o.ID,
                        o.RECIPIENT_NAME,
                        o.TOTAL,
                        o.CURRENCY,
                        o.STATUS,
                        o.PAYMENT_STATUS,
                        o.VERSION,
                        o.CREATED_AT,
                        o.UPDATED_AT,
                        o.UPDATED_BY)
                .from(o)
                .leftJoin(c)
                .on(c.SHOP_ID.eq(o.SHOP_ID), c.ORDER_ID.eq(o.ID), c.STATE.ne("CANCELLED"))
                .where(where)
                .orderBy("asc".equals(q.direction()) ? sort.asc() : sort.desc(), o.ID.asc())
                .limit(page.getPageSize())
                .offset(page.getOffset())
                .fetch(r -> new Summary(
                        r.get(o.ID),
                        r.get(o.RECIPIENT_NAME),
                        r.get(o.TOTAL).toString(),
                        r.get(o.CURRENCY),
                        Status.valueOf(r.get(o.STATUS)),
                        Payment.valueOf(r.get(o.PAYMENT_STATUS)),
                        r.get(o.VERSION),
                        r.get(o.CREATED_AT).toInstant(),
                        r.get(o.UPDATED_AT).toInstant(),
                        r.get(c.CASE_ID) == null
                                ? null
                                : new Disposition(r.get(c.CASE_ID), r.get(c.KIND), r.get(c.STATE), r.get(c.VERSION)),
                        r.get(o.UPDATED_BY)));
        return new PageImpl<>(rows, page, count);
    }

    public Detail detail(UUID shopId, UUID id) {
        var o = dsl.selectFrom(ORDERS)
                .where(ORDERS.SHOP_ID.eq(shopId), ORDERS.ID.eq(id))
                .fetchOptional()
                .orElseThrow(() -> new BusinessException(OrderError.ORDER_NOT_FOUND));
        var l = ORDER_LINES;
        var lines = dsl.selectFrom(l)
                .where(l.SHOP_ID.eq(shopId), l.ORDER_ID.eq(id))
                .orderBy(l.POSITION)
                .fetch(r -> new Line(
                        r.getSkuId(),
                        r.getProductId(),
                        r.getProductName(),
                        r.getSkuCode(),
                        List.of(json.readValue(r.getSelections().data(), Selection[].class)),
                        r.getUnitPrice().toString(),
                        r.getQuantity(),
                        r.getLineTotal().toString()));
        var c = ORDER_COMMANDS;
        var timeline = dsl.selectFrom(c)
                .where(c.SHOP_ID.eq(shopId), c.ORDER_ID.eq(id))
                .orderBy(c.RESULTING_VERSION)
                .fetch(OrderRepository::receipt);
        var a = AFTER_SALES_CASES;
        var disposition = dsl.selectFrom(a)
                .where(a.SHOP_ID.eq(shopId), a.ORDER_ID.eq(id), a.STATE.ne("CANCELLED"))
                .fetchOne(r -> new Disposition(r.getCaseId(), r.getKind(), r.getState(), r.getVersion()));
        return new Detail(
                id,
                o.getRecipientName(),
                o.getTotal().toString(),
                o.getCurrency(),
                Status.valueOf(o.getStatus()),
                Payment.valueOf(o.getPaymentStatus()),
                o.getVersion(),
                o.getCreatedAt().toInstant(),
                o.getUpdatedAt().toInstant(),
                disposition,
                o.getUpdatedBy(),
                o.getPhone(),
                o.getAddress(),
                o.getNote(),
                o.getSource(),
                o.getPricedAt().toInstant(),
                o.getCreatedBy(),
                lines,
                timeline);
    }

    public Optional<Receipt> receipt(UUID shopId, UUID id, UUID commandId) {
        var c = ORDER_COMMANDS;
        return dsl.selectFrom(c)
                .where(c.SHOP_ID.eq(shopId), c.ORDER_ID.eq(id), c.COMMAND_ID.eq(commandId))
                .fetchOptional()
                .map(OrderRepository::receipt);
    }

    private static Receipt receipt(OrderCommandsRecord c) {
        return new Receipt(
                c.getOrderId(),
                c.getCommandId(),
                Action.valueOf(c.getAction()),
                c.getExpectedVersion(),
                c.getResultingVersion(),
                c.getFromStatus() == null ? null : Status.valueOf(c.getFromStatus()),
                c.getFromPaymentStatus() == null ? null : Payment.valueOf(c.getFromPaymentStatus()),
                Status.valueOf(c.getStatus()),
                Payment.valueOf(c.getPaymentStatus()),
                c.getActorId(),
                c.getCreatedAt().toInstant(),
                c.getCarrier(),
                c.getTracking(),
                c.getReason());
    }

    public Optional<Placement> original(UUID shopId, UUID id) {
        var o = ORDERS;
        var l = ORDER_LINES;
        return dsl.select(o.RECIPIENT_NAME, o.PHONE, o.ADDRESS, o.NOTE)
                .from(o)
                .where(o.SHOP_ID.eq(shopId), o.ID.eq(id))
                .fetchOptional()
                .map(r -> {
                    var lines = dsl.select(l.SKU_ID, l.QUANTITY, l.UNIT_PRICE)
                            .from(l)
                            .where(l.SHOP_ID.eq(shopId), l.ORDER_ID.eq(id))
                            .orderBy(l.POSITION)
                            .fetch(line -> new Item(
                                    line.value1(), line.value2(), line.value3().toString()));
                    return new Placement(id, r.value1(), r.value2(), r.value3(), r.value4(), lines);
                });
    }

    public void place(UUID shopId, Placement input, String currency, List<Line> lines, Receipt event) {
        var o = ORDERS;
        var at = event.createdAt().atOffset(UTC);
        var total =
                lines.stream().map(line -> new BigInteger(line.lineTotal())).reduce(BigInteger.ZERO, BigInteger::add);
        dsl.insertInto(o)
                .set(o.SHOP_ID, shopId)
                .set(o.ID, input.orderId())
                .set(o.CURRENCY, currency)
                .set(o.RECIPIENT_NAME, input.recipientName())
                .set(o.PHONE, input.phone())
                .set(o.ADDRESS, input.address())
                .set(o.NOTE, input.note())
                .set(o.TOTAL, total)
                .set(o.PRICED_AT, at)
                .set(o.CREATED_AT, at)
                .set(o.CREATED_BY, event.actorId())
                .set(o.UPDATED_AT, at)
                .set(o.UPDATED_BY, event.actorId())
                .execute();
        var l = ORDER_LINES;
        var insert = dsl.insertInto(
                l,
                l.SHOP_ID,
                l.ORDER_ID,
                l.POSITION,
                l.SKU_ID,
                l.PRODUCT_ID,
                l.PRODUCT_NAME,
                l.SKU_CODE,
                l.SELECTIONS,
                l.UNIT_PRICE,
                l.QUANTITY,
                l.LINE_TOTAL);
        int position = 0;
        for (var line : lines) {
            insert.values(
                    shopId,
                    input.orderId(),
                    position++,
                    line.skuId(),
                    line.productId(),
                    line.productName(),
                    line.skuCode(),
                    JSONB.valueOf(json.writeValueAsString(line.selections())),
                    Long.valueOf(line.unitPrice()),
                    line.quantity(),
                    new BigInteger(line.lineTotal()));
        }
        insert.execute();
        append(shopId, event);
    }

    public State lock(UUID shopId, UUID id) {
        var o = ORDERS;
        return dsl.select(o.STATUS, o.PAYMENT_STATUS, o.VERSION)
                .from(o)
                .where(o.SHOP_ID.eq(shopId), o.ID.eq(id))
                .forUpdate()
                .fetchOptional(r -> new State(Status.valueOf(r.value1()), Payment.valueOf(r.value2()), r.value3()))
                .orElseThrow(() -> new BusinessException(OrderError.ORDER_NOT_FOUND));
    }

    public void transition(UUID shopId, Receipt event) {
        var o = ORDERS;
        int count = dsl.update(o)
                .set(o.STATUS, event.status().name())
                .set(o.PAYMENT_STATUS, event.paymentStatus().name())
                .set(o.VERSION, event.resultingVersion())
                .set(o.UPDATED_AT, event.createdAt().atOffset(UTC))
                .set(o.UPDATED_BY, event.actorId())
                .where(o.SHOP_ID.eq(shopId), o.ID.eq(event.orderId()), o.VERSION.eq(event.expectedVersion()))
                .execute();
        if (count != 1) throw new BusinessException(OrderError.ORDER_VERSION_CONFLICT);
        append(shopId, event);
    }

    private void append(UUID shopId, Receipt event) {
        var c = ORDER_COMMANDS;
        dsl.insertInto(c)
                .set(c.SHOP_ID, shopId)
                .set(c.ORDER_ID, event.orderId())
                .set(c.COMMAND_ID, event.commandId())
                .set(c.ACTION, event.action().name())
                .set(c.EXPECTED_VERSION, event.expectedVersion())
                .set(c.RESULTING_VERSION, event.resultingVersion())
                .set(
                        c.FROM_STATUS,
                        event.fromStatus() == null ? null : event.fromStatus().name())
                .set(
                        c.FROM_PAYMENT_STATUS,
                        event.fromPaymentStatus() == null
                                ? null
                                : event.fromPaymentStatus().name())
                .set(c.STATUS, event.status().name())
                .set(c.PAYMENT_STATUS, event.paymentStatus().name())
                .set(c.ACTOR_ID, event.actorId())
                .set(c.CREATED_AT, event.createdAt().atOffset(UTC))
                .set(c.CARRIER, event.carrier())
                .set(c.TRACKING, event.tracking())
                .set(c.REASON, event.reason())
                .execute();
    }

    public static boolean duplicatePlacement(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql
                    && "23505".equals(sql.getSQLState())
                    && sql.getMessage() != null
                    && sql.getMessage().contains("\"orders_pk\"")) return true;
        }
        return false;
    }
}
