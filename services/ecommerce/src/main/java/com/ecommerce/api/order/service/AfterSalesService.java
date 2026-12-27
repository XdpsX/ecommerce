package com.ecommerce.api.order.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.inventory.service.InventoryReturns;
import com.ecommerce.api.order.dto.AfterSalesInput;
import com.ecommerce.api.order.dto.AfterSalesListQuery;
import com.ecommerce.api.order.dto.AfterSalesView.Action;
import com.ecommerce.api.order.dto.AfterSalesView.Context;
import com.ecommerce.api.order.dto.AfterSalesView.Detail;
import com.ecommerce.api.order.dto.AfterSalesView.Inspection;
import com.ecommerce.api.order.dto.AfterSalesView.Kind;
import com.ecommerce.api.order.dto.AfterSalesView.Receipt;
import com.ecommerce.api.order.dto.AfterSalesView.State;
import com.ecommerce.api.order.dto.AfterSalesView.Summary;
import com.ecommerce.api.order.dto.OrderView.Payment;
import com.ecommerce.api.order.dto.OrderView.Status;
import com.ecommerce.api.order.exception.AfterSalesError;
import com.ecommerce.api.order.repository.AfterSalesRepository;
import com.ecommerce.api.order.repository.AfterSalesRepository.Current;
import com.ecommerce.api.order.repository.OrderRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shop.adapter.persistence.ShopRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AfterSalesService {
    private final OrderRepository orders;
    private final AfterSalesRepository cases;
    private final ShopRepository shops;
    private final PlatformTransactionManager manager;
    private final Clock clock;
    private final InventoryReturns inventory;

    public Receipt open(UUID shop, AfterSalesInput.Open input, UUID actor) {
        return write(shop, input.orderId(), input.caseId(), input.caseId(), Action.OPEN, input, actor, target -> {
            var order = orders.detail(shop, input.orderId());
            if (order.version() != input.expectedOrderVersion())
                throw new BusinessException(AfterSalesError.AFTER_SALES_ORDER_VERSION_CONFLICT);
            if (cases.blocksDelivery(shop, input.orderId()))
                throw new BusinessException(AfterSalesError.AFTER_SALES_CASE_EXISTS);
            Kind kind;
            if (order.status() == Status.SHIPPED && order.paymentStatus() == Payment.UNCOLLECTED)
                kind = Kind.FAILED_DELIVERY;
            else if (order.status() == Status.DELIVERED && order.paymentStatus() == Payment.COLLECTED)
                kind = Kind.CUSTOMER_RETURN;
            else throw new BusinessException(AfterSalesError.AFTER_SALES_TRANSITION_INVALID);
            confirm(kind, input.noCodCollectedConfirmed());
            var proof = cases.evidence(shop, order);
            var event = new Receipt(
                    shop,
                    input.orderId(),
                    input.caseId(),
                    input.caseId(),
                    Action.OPEN,
                    order.version(),
                    0,
                    kind,
                    State.OPEN,
                    actor,
                    now(),
                    input.reason(),
                    input.noCodCollectedConfirmed(),
                    null,
                    null,
                    kind == Kind.CUSTOMER_RETURN && !order.total().equals("0"),
                    null,
                    null,
                    null,
                    null,
                    null);
            cases.create(event, order, proof);
            return event;
        });
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void confirm(Kind kind, Boolean confirmation) {
        if ((kind == Kind.FAILED_DELIVERY) != Boolean.TRUE.equals(confirmation))
            throw new BusinessException(CommonError.VALIDATION_FAILED);
    }

    public Receipt cancel(UUID shop, UUID id, AfterSalesInput.Cancel input, UUID actor) {
        return write(shop, null, id, input.commandId(), Action.CANCEL, input, actor, target -> {
            target.require(input.expectedVersion(), State.OPEN);
            return new Receipt(
                    shop,
                    target.order(),
                    id,
                    input.commandId(),
                    Action.CANCEL,
                    input.expectedVersion(),
                    1,
                    target.current().kind(),
                    State.CANCELLED,
                    actor,
                    now(),
                    input.reason(),
                    null,
                    null,
                    null,
                    false,
                    null,
                    null,
                    null,
                    null,
                    null);
        });
    }

    private record Target(UUID order, Current current) {
        void require(long expected, State state) {
            if (current.version() != expected)
                throw new BusinessException(AfterSalesError.AFTER_SALES_VERSION_CONFLICT);
            if (current.state() != state) throw new BusinessException(AfterSalesError.AFTER_SALES_TRANSITION_INVALID);
        }
    }

    private Receipt write(
            UUID shop,
            UUID openingOrder,
            UUID id,
            UUID command,
            Action action,
            Object input,
            UUID actor,
            Function<Target, Receipt> apply) {
        var tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setTimeout(10);
        try {
            return tx.execute(status -> {
                orders.setLocalWriteTimeouts();
                shops.findOwned(shop, actor);
                UUID order = openingOrder == null ? cases.orderId(shop, id) : openingOrder;
                orders.lock(shop, order);
                var target = new Target(order, openingOrder == null ? cases.lock(shop, id) : null);
                var replay = cases.replay(shop, order, id, command, action, input);
                if (replay.isPresent()) return replay.get();
                var event = apply.apply(target);
                cases.append(event, input);
                if (action == Action.RECEIVE) {
                    cases.inspect(event);
                    var additions = event.lines().stream()
                            .filter(l -> l.restockQuantity() > 0)
                            .collect(Collectors.toMap(Inspection::skuId, Inspection::restockQuantity));
                    inventory.restock(shop, order, id, command, additions, actor, event.createdAt());
                }
                return event;
            });
        } catch (RuntimeException failure) {
            if (!AfterSalesRepository.duplicateIdentity(failure)) throw failure;
            // Different orders may contend for a shop-scoped command ID. Inspect the winner after rollback.
            return tx.execute(status -> {
                orders.setLocalWriteTimeouts();
                shops.findOwned(shop, actor);
                UUID order = openingOrder == null ? cases.orderId(shop, id) : openingOrder;
                orders.lock(shop, order);
                if (openingOrder == null) cases.lock(shop, id);
                return cases.replay(shop, order, id, command, action, input).orElseThrow(() -> failure);
            });
        }
    }

    public Receipt receive(UUID shop, UUID id, AfterSalesInput.Receive input, UUID actor) {
        return write(shop, null, id, input.commandId(), Action.RECEIVE, input, actor, target -> {
            target.require(input.expectedVersion(), State.OPEN);
            var current = target.current();
            confirm(current.kind(), input.noCodCollectedConfirmed());
            var original = cases.quantities(shop, target.order());
            if (original.size() != input.lines().size()) throw new BusinessException(CommonError.VALIDATION_FAILED);
            var lines = input.lines().stream()
                    .map(l -> {
                        Integer quantity = original.get(l.skuId());
                        if (quantity == null || quantity < l.restockQuantity())
                            throw new BusinessException(CommonError.VALIDATION_FAILED);
                        return new Inspection(l.skuId(), quantity, l.restockQuantity());
                    })
                    .toList();
            boolean failed = current.kind() == Kind.FAILED_DELIVERY;
            boolean due = !failed && !current.total().equals("0");
            return new Receipt(
                    shop,
                    target.order(),
                    id,
                    input.commandId(),
                    Action.RECEIVE,
                    input.expectedVersion(),
                    1,
                    current.kind(),
                    due ? State.RECEIVED : State.CLOSED,
                    actor,
                    now(),
                    null,
                    input.noCodCollectedConfirmed(),
                    input.inspectionNote(),
                    lines,
                    due,
                    due ? null : failed ? "UNCOLLECTED" : "ZERO_TOTAL",
                    null,
                    null,
                    null,
                    null);
        });
    }

    @Transactional(readOnly = true)
    public Receipt receipt(UUID shop, UUID id, UUID command, UUID actor) {
        shops.findOwned(shop, actor);
        return cases.receipt(shop, id, command);
    }

    public Receipt recordRefund(UUID shop, UUID id, AfterSalesInput.Refund input, UUID actor) {
        return write(shop, null, id, input.commandId(), Action.RECORD_REFUND, input, actor, target -> {
            target.require(input.expectedVersion(), State.RECEIVED);
            var current = target.current();
            var order = orders.detail(shop, target.order());
            if (current.kind() != Kind.CUSTOMER_RETURN
                    || order.status() != Status.DELIVERED
                    || order.paymentStatus() != Payment.COLLECTED
                    || order.total().equals("0")
                    || !current.total().equals(order.total())
                    || !current.currency().equals(order.currency())
                    || !current.evidenceId().equals(cases.evidence(shop, order)))
                throw new BusinessException(AfterSalesError.AFTER_SALES_COLLECTION_CONFLICT);
            return new Receipt(
                    shop,
                    target.order(),
                    id,
                    input.commandId(),
                    Action.RECORD_REFUND,
                    input.expectedVersion(),
                    2,
                    current.kind(),
                    State.CLOSED,
                    actor,
                    now(),
                    null,
                    null,
                    null,
                    null,
                    false,
                    "REFUNDED",
                    order.total(),
                    order.currency(),
                    input.externalReference(),
                    input.note());
        });
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Summary> list(UUID shop, AfterSalesListQuery query, UUID actor) {
        shops.findOwned(shop, actor);
        return cases.list(shop, query);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Context context(UUID shop, UUID orderId, UUID actor) {
        shops.findOwned(shop, actor);
        return project(shop, orderId, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail detail(UUID shop, UUID id, UUID actor) {
        shops.findOwned(shop, actor);
        var orderId = cases.orderId(shop, id);
        var timeline = cases.timeline(shop, id);
        var latest = timeline.getLast();
        return new Detail(
                id,
                latest.kind(),
                latest.state(),
                latest.resultingVersion(),
                project(shop, orderId, latest.kind()),
                timeline);
    }

    private Context project(UUID shop, UUID orderId, Kind originalKind) {
        var order = orders.detail(shop, orderId);
        boolean supported = order.status() == Status.SHIPPED || order.status() == Status.DELIVERED;
        var proof = supported ? cases.evidence(shop, order) : null;
        if (originalKind == Kind.FAILED_DELIVERY)
            proof = order.timeline().stream()
                    .filter(r -> r.status() == Status.SHIPPED)
                    .findFirst()
                    .orElseThrow()
                    .commandId();
        UUID evidence = proof;
        var event = order.timeline().stream()
                .filter(r -> r.commandId().equals(evidence))
                .findFirst()
                .orElse(null);
        return new Context(
                orderId,
                order.version(),
                order.recipientName(),
                order.total(),
                order.currency(),
                order.status(),
                order.paymentStatus(),
                order.lines(),
                order.afterSales(),
                supported && order.afterSales() == null,
                evidence,
                event == null ? null : event.actorId(),
                event == null ? null : event.createdAt());
    }
}
