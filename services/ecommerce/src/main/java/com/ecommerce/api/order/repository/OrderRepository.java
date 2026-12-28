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

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.generated.jooq.tables.records.OrderCommandsRecord;
import com.ecommerce.api.order.dto.AfterSalesView.Disposition;
import com.ecommerce.api.order.dto.CustomerOrderView;
import com.ecommerce.api.order.dto.CustomerPlacementReceipt;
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
        var order = ORDERS;
        var o = dsl.select(
                        order.RECIPIENT_NAME,
                        order.TOTAL,
                        order.CURRENCY,
                        order.STATUS,
                        order.PAYMENT_STATUS,
                        order.VERSION,
                        order.CREATED_AT,
                        order.UPDATED_AT,
                        order.UPDATED_BY,
                        order.PHONE,
                        order.ADDRESS,
                        order.NOTE,
                        order.SOURCE,
                        order.PRICED_AT,
                        order.CREATED_BY)
                .from(order)
                .where(order.SHOP_ID.eq(shopId), order.ID.eq(id))
                .fetchOptional(r -> r.into(order))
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

    private static Condition customer(UUID subject) {
        return ORDERS.SOURCE.eq("STOREFRONT_CART").and(ORDERS.CUSTOMER_SUBJECT.eq(subject));
    }

    public Optional<UUID> checkoutOrder(UUID subject, UUID shopId, long version) {
        var o = ORDERS;
        return dsl.select(o.ID)
                .from(o)
                .where(customer(subject), o.SHOP_ID.eq(shopId), o.CHECKOUT_CART_VERSION.eq(version))
                .fetchOptional(o.ID);
    }

    public Optional<Placement> customerOriginal(UUID subject, UUID shopId, UUID id) {
        return original(shopId, id, customer(subject));
    }

    public boolean claimed(UUID subject, UUID shopId, UUID id) {
        return dsl.fetchExists(ORDERS, customer(subject), ORDERS.SHOP_ID.eq(shopId), ORDERS.ID.eq(id));
    }

    public CustomerPlacementReceipt placement(UUID subject, UUID shopId, UUID id) {
        var o = ORDERS;
        return dsl.select(o.CREATED_AT, o.TOTAL, o.CURRENCY)
                .from(o)
                .where(customer(subject), o.SHOP_ID.eq(shopId), o.ID.eq(id))
                .fetchOptional(r -> new CustomerPlacementReceipt(
                        id,
                        shopId,
                        r.value1().toInstant(),
                        r.value2().toString(),
                        r.value3(),
                        Status.PLACED,
                        Payment.UNCOLLECTED))
                .orElseThrow(() -> new BusinessException(OrderError.ORDER_NOT_FOUND));
    }

    public CustomerOrderView.Index customerIndex(UUID subject, int page) {
        var o = ORDERS;
        var items = dsl.select(o.ID, o.SHOP_ID, o.CREATED_AT, o.TOTAL, o.CURRENCY, o.STATUS, o.PAYMENT_STATUS)
                .from(o)
                .where(customer(subject))
                .orderBy(o.CREATED_AT.desc(), o.SHOP_ID, o.ID)
                .limit(25)
                .offset(24L * page)
                .fetch(r -> new CustomerOrderView.Summary(
                        r.get(o.ID),
                        r.get(o.SHOP_ID),
                        r.get(o.CREATED_AT).toInstant(),
                        r.get(o.TOTAL).toString(),
                        r.get(o.CURRENCY),
                        Status.valueOf(r.get(o.STATUS)),
                        Payment.valueOf(r.get(o.PAYMENT_STATUS))));
        return new CustomerOrderView.Index(items.subList(0, Math.min(items.size(), 24)), items.size() > 24);
    }

    public CustomerOrderView.Detail customerDetail(UUID subject, UUID shopId, UUID id) {
        var o = ORDERS;
        var scope = customer(subject).and(o.SHOP_ID.eq(shopId)).and(o.ID.eq(id));
        var order = dsl.select(
                        o.CREATED_AT,
                        o.TOTAL,
                        o.CURRENCY,
                        o.STATUS,
                        o.PAYMENT_STATUS,
                        o.RECIPIENT_NAME,
                        o.PHONE,
                        o.ADDRESS,
                        o.NOTE)
                .from(o)
                .where(scope)
                .fetchOptional()
                .orElseThrow(() -> new BusinessException(OrderError.ORDER_NOT_FOUND));
        var l = ORDER_LINES;
        var lines = dsl.select(l.fields())
                .from(l)
                .join(o)
                .on(o.SHOP_ID.eq(l.SHOP_ID), o.ID.eq(l.ORDER_ID))
                .where(scope)
                .orderBy(l.POSITION)
                .fetch(r -> new CustomerOrderView.Line(
                        r.get(l.SKU_ID),
                        r.get(l.PRODUCT_ID),
                        r.get(l.PRODUCT_NAME),
                        r.get(l.SKU_CODE),
                        customerSelections(r.get(l.SELECTIONS)),
                        r.get(l.UNIT_PRICE).toString(),
                        r.get(l.QUANTITY),
                        r.get(l.LINE_TOTAL).toString()));
        return new CustomerOrderView.Detail(
                id,
                shopId,
                order.get(o.CREATED_AT).toInstant(),
                order.get(o.TOTAL).toString(),
                order.get(o.CURRENCY),
                Status.valueOf(order.get(o.STATUS)),
                Payment.valueOf(order.get(o.PAYMENT_STATUS)),
                order.get(o.RECIPIENT_NAME),
                order.get(o.PHONE),
                order.get(o.ADDRESS),
                order.get(o.NOTE),
                lines);
    }

    private List<CustomerOrderView.Selection> customerSelections(JSONB selections) {
        return java.util.Arrays.stream(json.readValue(selections.data(), Selection[].class))
                .map(s -> new CustomerOrderView.Selection(s.optionName(), s.valueName()))
                .toList();
    }

    public Optional<Placement> original(UUID shopId, UUID id) {
        return original(shopId, id, ORDERS.SOURCE.eq("BACKOFFICE_API"));
    }

    private Optional<Placement> original(UUID shopId, UUID id, Condition scope) {
        var o = ORDERS;
        var l = ORDER_LINES;
        return dsl.select(o.RECIPIENT_NAME, o.PHONE, o.ADDRESS, o.NOTE)
                .from(o)
                .where(o.SHOP_ID.eq(shopId), o.ID.eq(id), scope)
                .fetchOptional()
                .map(r -> {
                    var lines = dsl.select(l.SKU_ID, l.QUANTITY, l.UNIT_PRICE)
                            .from(l)
                            .join(o)
                            .on(o.SHOP_ID.eq(l.SHOP_ID), o.ID.eq(l.ORDER_ID))
                            .where(l.SHOP_ID.eq(shopId), l.ORDER_ID.eq(id), scope)
                            .orderBy(l.POSITION)
                            .fetch(line -> new Item(
                                    line.value1(), line.value2(), line.value3().toString()));
                    return new Placement(id, r.value1(), r.value2(), r.value3(), r.value4(), lines);
                });
    }

    public void place(
            UUID shopId, Placement input, String currency, List<Line> lines, Receipt event, Long cartVersion) {
        var o = ORDERS;
        var at = event.createdAt().atOffset(UTC);
        var total =
                lines.stream().map(line -> new BigInteger(line.lineTotal())).reduce(BigInteger.ZERO, BigInteger::add);
        var order = dsl.insertInto(o)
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
                .set(o.UPDATED_BY, event.actorId());
        if (cartVersion != null) {
            order.set(o.SOURCE, "STOREFRONT_CART")
                    .set(o.CUSTOMER_SUBJECT, event.actorId())
                    .set(o.CHECKOUT_CART_VERSION, cartVersion);
        }
        order.execute();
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
                    && (sql.getMessage().contains("\"orders_pk\"")
                            || sql.getMessage().contains("\"orders_checkout_unique\""))) return true;
        }
        return false;
    }
}
