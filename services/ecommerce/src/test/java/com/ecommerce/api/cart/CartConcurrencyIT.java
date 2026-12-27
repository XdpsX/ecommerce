package com.ecommerce.api.cart;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.ecommerce.api.shared.error.BusinessException;

class CartConcurrencyIT extends CartFixture {
    @Test
    void simultaneousCreationAndSameVersionEditsHaveOneWinner() throws Exception {
        for (int version = 0; version < 2; version++) {
            var one = input(version, null, version * 2 + 1);
            var two = input(version, null, version * 2 + 2);
            assertThat(race(() -> carts.replace(customer, shop, one), () -> carts.replace(customer, shop, two)))
                    .containsExactlyInAnyOrder("OK", "CART_VERSION_CONFLICT");
            assertThat(carts.get(customer, shop).version()).isEqualTo(version + 1);
        }
    }

    @Test
    void sameIdCommitsOnceAndDifferentIdsConflict() throws Exception {
        var request = input(0, UUID.randomUUID(), 3);
        assertThat(race(
                        () -> carts.importGuest(customer, shop, request),
                        () -> carts.importGuest(customer, shop, request)))
                .containsExactly("OK", "OK");
        assertThat(carts.get(customer, shop).version()).isOne();
        assertThat(race(
                        () -> carts.importGuest(customer, shop, input(1, UUID.randomUUID(), 1)),
                        () -> carts.importGuest(customer, shop, input(1, UUID.randomUUID(), 1))))
                .containsExactlyInAnyOrder("OK", "CART_VERSION_CONFLICT");
        var view = carts.get(customer, shop);
        assertThat(view.lines().getFirst().quantity()).isEqualTo(4);
        assertThat(view.version()).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM customer_cart_imports WHERE subject=?", Integer.class, customer))
                .isEqualTo(2);
    }

    private List<String> race(Runnable first, Runnable second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(atBarrier(start, first));
            var b = pool.submit(atBarrier(start, second));
            return List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
        }
    }

    private static Callable<String> atBarrier(CyclicBarrier start, Runnable task) {
        return () -> {
            start.await(5, TimeUnit.SECONDS);
            try {
                task.run();
                return "OK";
            } catch (BusinessException ex) {
                return ex.code();
            }
        };
    }
}
