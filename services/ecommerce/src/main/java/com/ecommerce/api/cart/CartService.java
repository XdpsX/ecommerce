package com.ecommerce.api.cart;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.shared.error.BusinessException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CartService {
    private final CartRepository carts;
    private final CartQuote pricing;

    public record CheckoutSnapshot(long version, List<CartInput.Line> lines) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public CheckoutSnapshot lockForCheckout(UUID subject, UUID shopId) {
        long version = carts.lock(subject, shopId);
        return new CheckoutSnapshot(
                version, List.copyOf(requests(carts.lines(subject, shopId)).values()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void consumeForCheckout(UUID subject, UUID shopId, long expectedVersion) {
        carts.clearAndAdvance(subject, shopId, expectedVersion);
    }

    public CartView.Index index(UUID subject, int page) {
        if (page < 0) throw CartInput.invalid();
        return carts.index(subject, page);
    }

    public CartView quote(UUID shopId, CartInput input) {
        return pricing.evaluate(shopId, 0, input.lines(), Map.of(), CartQuote.Operation.READ);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CartView get(UUID subject, UUID shopId) {
        long version = carts.version(subject, shopId);
        var saved = carts.lines(subject, shopId);
        return pricing.evaluate(shopId, version, requests(saved), saved, CartQuote.Operation.READ);
    }

    @Transactional
    public CartView replace(UUID subject, UUID shopId, CartInput input) {
        long version = carts.lock(subject, shopId);
        checkVersion(version, input);
        var saved = carts.lines(subject, shopId);
        boolean changed = !requests(saved).equals(input.lines());
        var view = pricing.evaluate(
                shopId, changed ? version + 1 : version, input.lines(), saved, CartQuote.Operation.EDIT);
        if (changed) carts.save(subject, view);
        return view;
    }

    @Transactional
    public CartView.ImportReceipt importGuest(UUID subject, UUID shopId, CartInput input) {
        long version = carts.lock(subject, shopId);
        UUID id = input.importId();
        var previous = carts.findImport(subject, shopId, id);
        String payload = payload(input);
        if (previous != null) {
            if (!payload.equals(previous.payload())) throw new BusinessException(CartError.CART_IMPORT_REUSED);
            return new CartView.ImportReceipt(id, shopId, previous.resultingVersion());
        }
        checkVersion(version, input);
        var saved = carts.lines(subject, shopId);
        var merged = requests(saved);
        for (var guest : input.lines().values()) {
            var existing = saved.get(guest.skuId());
            int quantity = guest.quantity() + (existing == null ? 0 : existing.quantity());
            merged.put(guest.skuId(), new CartInput.Line(guest.productId(), guest.skuId(), quantity));
            if (quantity > 999 || merged.size() > 50) throw new BusinessException(CartError.CART_MERGE_LIMIT);
        }
        var view = pricing.evaluate(shopId, version + 1, merged, saved, CartQuote.Operation.IMPORT);
        carts.save(subject, view);
        var receipt = new CartView.ImportReceipt(id, shopId, view.version());
        carts.recordImport(subject, receipt, payload);
        return receipt;
    }

    public CartView.ImportReceipt findImport(UUID subject, UUID shopId, UUID id) {
        var result = carts.findImport(subject, shopId, id);
        if (result == null) throw new BusinessException(CartError.CART_IMPORT_NOT_FOUND);
        return new CartView.ImportReceipt(id, shopId, result.resultingVersion());
    }

    private static String payload(CartInput input) {
        var payload = new StringBuilder().append(input.expectedVersion());
        for (var line : new TreeMap<>(input.lines()).values()) {
            payload.append('/')
                    .append(line.productId())
                    .append('/')
                    .append(line.skuId())
                    .append('/')
                    .append(line.quantity());
        }
        return payload.toString();
    }

    private static void checkVersion(long version, CartInput input) {
        if (version != input.expectedVersion()) throw new BusinessException(CartError.CART_VERSION_CONFLICT);
    }

    private static Map<UUID, CartInput.Line> requests(Map<UUID, CartRepository.Saved> saved) {
        var lines = new LinkedHashMap<UUID, CartInput.Line>();
        for (var line : saved.values())
            lines.put(line.skuId(), new CartInput.Line(line.productId(), line.skuId(), line.quantity()));
        return lines;
    }
}
