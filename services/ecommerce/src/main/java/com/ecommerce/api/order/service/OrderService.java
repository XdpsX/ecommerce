package com.ecommerce.api.order.service;

import static com.ecommerce.api.order.exception.OrderError.ORDER_COMMAND_CONFLICT;
import static com.ecommerce.api.order.exception.OrderError.ORDER_COMMAND_NOT_FOUND;
import static com.ecommerce.api.order.exception.OrderError.ORDER_NOT_SELLABLE;
import static com.ecommerce.api.order.exception.OrderError.ORDER_PRICE_CHANGED;
import static com.ecommerce.api.order.exception.OrderError.ORDER_SKU_NOT_FOUND;
import static com.ecommerce.api.order.exception.OrderError.ORDER_TRANSITION_INVALID;
import static com.ecommerce.api.order.exception.OrderError.ORDER_VERSION_CONFLICT;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.cart.CartError;
import com.ecommerce.api.cart.CartInput;
import com.ecommerce.api.cart.CartService;
import com.ecommerce.api.inventory.service.InventoryReservations;
import com.ecommerce.api.order.dto.CustomerOrderView;
import com.ecommerce.api.order.dto.CustomerPlacement;
import com.ecommerce.api.order.dto.CustomerPlacementReceipt;
import com.ecommerce.api.order.dto.OrderInput.Command;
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
import com.ecommerce.api.order.exception.CheckoutAlreadyPlaced;
import com.ecommerce.api.order.repository.AfterSalesRepository;
import com.ecommerce.api.order.repository.OrderRepository;
import com.ecommerce.api.product.dto.SaleSnapshot;
import com.ecommerce.api.product.repository.SaleCatalog;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shop.adapter.persistence.ShopRepository;
import com.ecommerce.api.shop.application.model.ShopView;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final OrderRepository orders;
    private final CartService carts;
    private final AfterSalesRepository cases;
    private final ShopRepository shops;
    private final SaleCatalog catalog;
    private final InventoryReservations inventory;
    private final PlatformTransactionManager manager;
    private final Clock clock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Summary> list(UUID shopId, OrderListQuery query, UUID actor) {
        shops.findOwned(shopId, actor);
        return orders.list(shopId, query);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail detail(UUID shopId, UUID id, UUID actor) {
        shops.findOwned(shopId, actor);
        return orders.detail(shopId, id);
    }

    @Transactional(readOnly = true)
    public Receipt receipt(UUID shopId, UUID id, UUID commandId, UUID actor) {
        shops.findOwned(shopId, actor);
        return orders.receipt(shopId, id, commandId).orElseThrow(() -> new BusinessException(ORDER_COMMAND_NOT_FOUND));
    }

    private TransactionTemplate write() {
        var transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(10);
        return transaction;
    }

    public Receipt place(UUID shopId, Placement input, UUID actor) {
        try {
            return write().execute(tx -> placeOrReplay(shopId, input, actor));
        } catch (RuntimeException failure) {
            if (!OrderRepository.duplicatePlacement(failure)) throw failure;
            // Disjoint products can race for the same order ID. Read the winner only after rollback.
            return write().execute(tx -> {
                orders.setLocalWriteTimeouts();
                shops.findOwned(shopId, actor);
                return replay(shopId, input).orElseThrow(() -> new BusinessException(ORDER_COMMAND_CONFLICT));
            });
        }
    }

    private Receipt placeOrReplay(UUID shopId, Placement input, UUID actor) {
        orders.setLocalWriteTimeouts();
        shops.findOwned(shopId, actor);
        var existing = replay(shopId, input);
        if (existing.isPresent()) return existing.get();

        var shop = shops.lockOwnedForSale(shopId, actor);
        var ids = input.lines().stream().map(Item::skuId).toList();
        boolean found = catalog.lockProducts(shopId, ids);
        var committed = replay(shopId, input);
        if (committed.isPresent()) return committed.get();
        if (!found) throw new BusinessException(ORDER_SKU_NOT_FOUND);
        return reserve(shopId, shop, input, ids, actor, null);
    }

    public CustomerOrderView.Index customerIndex(UUID subject, int page) {
        if (page < 0) throw new BusinessException(CommonError.BAD_REQUEST);
        return orders.customerIndex(subject, page);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CustomerOrderView.Detail customerDetail(UUID subject, UUID shopId, UUID id) {
        return orders.customerDetail(subject, shopId, id);
    }

    public CustomerPlacementReceipt placement(UUID subject, UUID shopId, UUID id) {
        return orders.placement(subject, shopId, id);
    }

    public record PlacementResult(CustomerPlacementReceipt receipt, boolean replayed) {}

    public PlacementResult placeCustomer(UUID shopId, CustomerPlacement input, UUID subject) {
        try {
            return write().execute(tx -> checkout(shopId, input, subject));
        } catch (RuntimeException failure) {
            if (!OrderRepository.duplicatePlacement(failure)) throw failure;
            return write().execute(tx -> {
                orders.setLocalWriteTimeouts();
                return customerReplay(shopId, input, subject)
                        .orElseThrow(() -> new BusinessException(ORDER_COMMAND_CONFLICT));
            });
        }
    }

    private PlacementResult checkout(UUID shopId, CustomerPlacement input, UUID subject) {
        orders.setLocalWriteTimeouts();
        var existing = customerReplay(shopId, input, subject);
        if (existing.isPresent()) return existing.get();

        var shop = shops.lockForSale(shopId);
        var placement = input.placement();
        var ids = placement.lines().stream().map(Item::skuId).toList();
        boolean found = catalog.lockProducts(shopId, ids);
        var cart = carts.lockForCheckout(subject, shopId);
        var committed = customerReplay(shopId, input, subject);
        if (committed.isPresent()) return committed.get();
        if (orders.claimed(subject, shopId, placement.orderId())) throw new BusinessException(ORDER_COMMAND_CONFLICT);

        var quantities =
                cart.lines().stream().collect(Collectors.toMap(CartInput.Line::skuId, CartInput.Line::quantity));
        if (cart.version() != input.expectedCartVersion()
                || quantities.size() != ids.size()
                || placement.lines().stream()
                        .anyMatch(item -> quantities.getOrDefault(item.skuId(), 0) != item.quantity()))
            throw new BusinessException(CartError.CART_VERSION_CONFLICT);
        if (!found) throw new BusinessException(ORDER_NOT_SELLABLE);
        reserve(shopId, shop, placement, ids, subject, cart.version());
        carts.consumeForCheckout(subject, shopId, cart.version());
        return new PlacementResult(orders.placement(subject, shopId, placement.orderId()), false);
    }

    private Optional<PlacementResult> customerReplay(UUID shopId, CustomerPlacement input, UUID subject) {
        return orders.checkoutOrder(subject, shopId, input.expectedCartVersion())
                .map(id -> {
                    if (!id.equals(input.placement().orderId())) throw new CheckoutAlreadyPlaced(id);
                    var original = orders.customerOriginal(subject, shopId, id).orElseThrow();
                    if (!original.equals(input.placement())) throw new BusinessException(ORDER_COMMAND_CONFLICT);
                    return new PlacementResult(orders.placement(subject, shopId, id), true);
                });
    }

    private Receipt reserve(UUID shopId, ShopView shop, Placement input, List<UUID> ids, UUID actor, Long cartVersion) {
        if (!"ACTIVE".equals(shop.status()) || !"PUBLIC".equals(shop.visibility()))
            throw new BusinessException(ORDER_NOT_SELLABLE);
        Instant at = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var snapshots = catalog.snapshots(shopId, ids, at);
        var lines = input.lines().stream()
                .map(item -> line(item, snapshots.get(item.skuId())))
                .toList();
        var event = new Receipt(
                input.orderId(),
                input.orderId(),
                Action.PLACE,
                null,
                0,
                null,
                null,
                Status.PLACED,
                Payment.UNCOLLECTED,
                actor,
                at,
                null,
                null,
                null);
        orders.place(shopId, input, shop.currency(), lines, event, cartVersion);
        var quantities = input.lines().stream().collect(Collectors.toMap(Item::skuId, Item::quantity));
        inventory.reserve(shopId, input.orderId(), quantities, actor, at);
        return event;
    }

    private static Line line(Item item, SaleSnapshot snapshot) {
        if (snapshot == null) throw new BusinessException(ORDER_SKU_NOT_FOUND);
        if (!snapshot.sellable()) throw new BusinessException(ORDER_NOT_SELLABLE);
        var price = snapshot.unitPrice().setScale(0);
        if (price.compareTo(new BigDecimal(item.expectedUnitPrice())) != 0)
            throw new BusinessException(ORDER_PRICE_CHANGED);
        return new Line(
                item.skuId(),
                snapshot.productId(),
                snapshot.productName(),
                snapshot.skuCode(),
                snapshot.selections(),
                price.toPlainString(),
                item.quantity(),
                price.multiply(BigDecimal.valueOf(item.quantity())).toPlainString());
    }

    private Optional<Receipt> replay(UUID shopId, Placement input) {
        return orders.original(shopId, input.orderId()).map(original -> {
            if (!input.equals(original)) throw new BusinessException(ORDER_COMMAND_CONFLICT);
            return orders.receipt(shopId, input.orderId(), input.orderId()).orElseThrow();
        });
    }

    public Receipt process(UUID shopId, UUID id, Command command, UUID actor) {
        if (id.equals(command.commandId())) throw new BusinessException(CommonError.VALIDATION_FAILED);
        return write().execute(tx -> {
            orders.setLocalWriteTimeouts();
            shops.findOwned(shopId, actor);
            var current = orders.lock(shopId, id);
            var existing = orders.receipt(shopId, id, command.commandId());
            if (existing.isPresent()) return replay(existing.get(), command);
            if (current.version() != command.expectedVersion()) throw new BusinessException(ORDER_VERSION_CONFLICT);
            var status = next(current.status(), command.action());
            if (status == Status.DELIVERED && cases.blocksDelivery(shopId, id))
                throw new BusinessException(ORDER_TRANSITION_INVALID);
            var payment = switch (status) {
                case DELIVERED -> Payment.COLLECTED;
                case CANCELLED -> Payment.VOIDED;
                default -> Payment.UNCOLLECTED;
            };
            Instant at = clock.instant().truncatedTo(ChronoUnit.MICROS);
            var event = new Receipt(
                    id,
                    command.commandId(),
                    command.action(),
                    command.expectedVersion(),
                    current.version() + 1,
                    current.status(),
                    current.payment(),
                    status,
                    payment,
                    actor,
                    at,
                    command.carrier(),
                    command.tracking(),
                    command.reason());
            orders.transition(shopId, event);
            if (status == Status.SHIPPED) inventory.consume(shopId, id, command.commandId(), actor, at);
            if (status == Status.CANCELLED) inventory.release(shopId, id, command.commandId(), actor, at);
            return event;
        });
    }

    private static Status next(Status current, Action action) {
        if (current == Status.PLACED && action == Action.CONFIRM) return Status.CONFIRMED;
        if (current == Status.CONFIRMED && action == Action.SHIP) return Status.SHIPPED;
        if (current == Status.SHIPPED && action == Action.DELIVER) return Status.DELIVERED;
        if ((current == Status.PLACED || current == Status.CONFIRMED) && action == Action.CANCEL)
            return Status.CANCELLED;
        throw new BusinessException(ORDER_TRANSITION_INVALID);
    }

    private static Receipt replay(Receipt original, Command command) {
        if (original.action() != command.action()
                || original.expectedVersion() != command.expectedVersion()
                || !Objects.equals(original.carrier(), command.carrier())
                || !Objects.equals(original.tracking(), command.tracking())
                || !Objects.equals(original.reason(), command.reason()))
            throw new BusinessException(ORDER_COMMAND_CONFLICT);
        return original;
    }
}
