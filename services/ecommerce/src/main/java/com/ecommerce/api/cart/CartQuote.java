package com.ecommerce.api.cart;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.ecommerce.api.product.repository.PublicCatalog;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CartQuote {
    private final PublicCatalog catalog;

    enum Operation {
        READ,
        EDIT,
        IMPORT
    }

    CartView evaluate(
            UUID shopId,
            long version,
            Map<UUID, CartInput.Line> desired,
            Map<UUID, CartRepository.Saved> saved,
            Operation operation) {
        var rows = catalog.evaluate(
                shopId,
                desired.keySet().toArray(UUID[]::new),
                desired.values().stream().map(CartInput.Line::quantity).toArray(Integer[]::new));
        var facts = new HashMap<UUID, PublicCatalog.LineFact>();
        for (var row : rows) facts.put(row.skuId(), row);
        var lines = new ArrayList<CartView.Line>();
        // VND is at most 999999999999 per unit, 999 units per line and 50 lines per cart.
        long subtotal = 0;
        boolean issues = false;
        for (var request : desired.values()) {
            var fact = facts.get(request.skuId());
            if (fact == null || !request.productId().equals(fact.productId())) throw CartInput.invalid();
            var previous = saved.get(request.skuId());
            Long price = fact.price();
            Long observed = previous == null ? null : previous.observed();
            if (operation == Operation.EDIT && previous == null && price == null) throw CartInput.invalid();
            if (price != null
                    && (operation == Operation.EDIT && (previous == null || previous.quantity() != request.quantity())
                            || operation == Operation.IMPORT && previous == null)) observed = price;
            boolean changed = price != null && observed != null && !price.equals(observed);
            var status = price == null
                    ? CartView.Status.UNAVAILABLE
                    : fact.sufficient() ? CartView.Status.AVAILABLE : CartView.Status.INSUFFICIENT_STOCK;
            issues |= changed || status != CartView.Status.AVAILABLE;
            long amount = price == null ? 0 : price * request.quantity();
            subtotal += amount;
            lines.add(new CartView.Line(
                    request.productId(),
                    request.skuId(),
                    request.quantity(),
                    fact.name(),
                    fact.variant(),
                    fact.image(),
                    price == null ? null : price.toString(),
                    observed == null ? null : observed.toString(),
                    changed,
                    status,
                    price == null ? null : Long.toString(amount)));
        }
        return new CartView(
                shopId,
                rows.isEmpty() ? null : rows.getFirst().shopName(),
                version,
                lines,
                Long.toString(subtotal),
                issues);
    }
}
