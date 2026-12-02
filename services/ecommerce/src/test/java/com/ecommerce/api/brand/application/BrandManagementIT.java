package com.ecommerce.api.brand.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.brand.adapter.web.BrandController;
import com.ecommerce.api.brand.application.exception.BrandException;
import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.application.model.BrandFilter;
import com.ecommerce.api.brand.application.model.BrandPageData;
import com.ecommerce.api.brand.application.model.BrandView;
import com.ecommerce.api.brand.application.port.BrandPersistence;
import com.ecommerce.api.brand.application.service.BrandService;
import com.ecommerce.api.brand.domain.service.BrandSlugPolicy;
import com.ecommerce.api.shared.error.GlobalExceptionHandler;

@SpringBootTest
@Import(BrandManagementIT.BarrierConfiguration.class)
@Testcontainers
class BrandManagementIT {
    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    BrandService service;

    @Autowired
    BarrierBrandPersistence persistence;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @AfterEach
    void clearBrands() {
        jdbc.update("DELETE FROM brands");
    }

    @Test
    void normalizesNamesAndAppliesAllStatusVisibilityCombinationsAndDefaults() {
        UUID actor = UUID.randomUUID();
        BrandView normalized = create(" Cafe\u0301 ", null, null, null, UUID.randomUUID(), actor);
        assertThat(normalized.name()).isEqualTo("Café");
        assertThat(normalized.slug()).isEqualTo("cafe");
        assertThat(normalized.status()).isEqualTo("INACTIVE");
        assertThat(normalized.visibility()).isEqualTo("PRIVATE");
        assertThat(normalized.effectivelyVisible()).isFalse();
        assertThat(normalized.createdBy()).isEqualTo(actor);
        assertThat(normalized.logoAssetId()).isNotNull();

        for (String status : List.of("ACTIVE", "INACTIVE")) {
            for (String visibility : List.of("PUBLIC", "PRIVATE")) {
                BrandView brand =
                        create("Combination " + status + " " + visibility, status, visibility, null, null, actor);
                assertThat(brand.effectivelyVisible())
                        .isEqualTo(status.equals("ACTIVE") && visibility.equals("PUBLIC"));
            }
        }
    }

    @Test
    void enforcesUnicodeCasefoldUniquenessAndSlugUniquenessInPostgres() {
        create("Straße", "ACTIVE", "PUBLIC", "strasse", null, UUID.randomUUID());
        assertThatThrownBy(() -> create("STRASSE", null, null, "different-slug", null, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> create("Different name", null, null, "strasse", null, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);

        create("Café", null, null, "cafe-accent", null, UUID.randomUUID());
        create("Cafe", null, null, "cafe-plain", null, UUID.randomUUID());
        assertThatThrownBy(() -> create("Cafe\u0301", null, null, "canonical-cafe", null, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
        create("Vietnamese Đặng", null, null, "vietnamese-dang", null, UUID.randomUUID());
        assertThatThrownBy(() -> create("Vietnamese đặng", null, null, "vietnamese-dang-2", null, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);

        UUID actor = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO brands(id, name, slug, status, visibility, version, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, ?, ?, 'INACTIVE', 'PRIVATE', 0, now(), ?, now(), ?)",
                UUID.randomUUID(),
                "Direct Straße",
                "direct-strasse",
                actor,
                actor);
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO brands(id, name, slug, status, visibility, version, created_at, created_by, updated_at, updated_by) "
                                + "VALUES (?, ?, ?, 'INACTIVE', 'PRIVATE', 0, now(), ?, now(), ?)",
                        UUID.randomUUID(),
                        "DIRECT STRASSE",
                        "direct-strasse-2",
                        actor,
                        actor))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void suggestsFirstAvailableSuffixAndFailsAfterBoundedCandidatesAreOccupied() {
        create("Acme", null, null, "acme", null, UUID.randomUUID());
        create("Acme One", null, null, "acme-1", null, UUID.randomUUID());
        assertThat(service.suggest("Acme")).isEqualTo("acme-2");

        for (String candidate : BrandSlugPolicy.candidates("exhaust")) {
            create("Occupied " + UUID.randomUUID(), null, null, candidate, null, UUID.randomUUID());
        }
        assertThatThrownBy(() -> service.suggest("Exhaust"))
                .isInstanceOfSatisfying(
                        BrandException.class,
                        exception -> assertThat(exception.code()).isEqualTo("BRAND_SLUG_SUGGESTION_UNAVAILABLE"));
    }

    @Test
    void listSearchIsLiteralAndCasefoldedAndPageBoundsRemainSafe() {
        create("Straße & Co", "ACTIVE", "PUBLIC", "strasse-co", null, UUID.randomUUID());
        create("Beta", "INACTIVE", "PUBLIC", "beta", null, UUID.randomUUID());
        create("alpha", "ACTIVE", "PRIVATE", "alpha", null, UUID.randomUUID());

        var searched = service.list(query(0, 20, "STRASSE", null, null, "name", "asc"));
        assertThat(searched.getContent()).extracting(BrandView::slug).containsExactly("strasse-co");
        assertThat(service.list(query(0, 20, "%", null, null, "name", "asc")).getContent())
                .isEmpty();
        assertThat(service.list(query(0, 20, null, "ACTIVE", "PUBLIC", "name", "asc"))
                        .getContent())
                .extracting(BrandView::slug)
                .containsExactly("strasse-co");
        assertThat(service.list(query(0, 2, null, null, null, "name", "asc")).getContent())
                .extracting(BrandView::name)
                .containsExactly("alpha", "Beta");
        assertThat(service.list(query(Integer.MAX_VALUE, 100, null, null, null, "createdAt", "desc")))
                .isEmpty();
        assertThatThrownBy(() -> service.list(query(0, 101, null, null, null, "name", "asc")))
                .isInstanceOf(BrandException.class);
    }

    @Test
    void logoActionsRenameNoopOptimisticCheckAndDeletePreserveMetadataRules() {
        UUID actor = UUID.randomUUID();
        UUID logo = UUID.randomUUID();
        BrandView created = create("Original Name", "ACTIVE", "PUBLIC", "original-name", logo, actor);
        BrandView noOp = service.update(
                created.id(), update(created, "Original Name", "original-name", null, "KEEP", null), actor);
        assertThat(noOp.version()).isEqualTo(created.version());
        assertThat(noOp.updatedAt()).isEqualTo(created.updatedAt());
        assertThat(noOp.updatedBy()).isEqualTo(created.updatedBy());

        BrandView renamed = service.update(
                created.id(), update(created, "Renamed", "original-name", null, "KEEP", null), UUID.randomUUID());
        assertThat(renamed.slug()).isEqualTo("original-name");
        assertThat(renamed.logoAssetId()).isEqualTo(logo);
        assertThat(renamed.version()).isEqualTo(created.version() + 1);
        assertThatThrownBy(() -> service.update(
                        renamed.id(),
                        update(renamed, "Renamed", "original-name", null, "KEEP", UUID.randomUUID()),
                        actor))
                .isInstanceOfSatisfying(
                        BrandException.class,
                        exception -> assertThat(exception.code()).isEqualTo("BAD_REQUEST"));
        assertThatThrownBy(() -> service.update(
                        renamed.id(), update(renamed, "Renamed", "original-name", null, "SET", null), actor))
                .isInstanceOf(BrandException.class);
        assertThatThrownBy(() -> service.update(
                        renamed.id(), update(renamed, "Renamed", "original-name", null, "UNKNOWN", null), actor))
                .isInstanceOf(BrandException.class);

        UUID replacement = UUID.randomUUID();
        BrandView setLogo = service.update(
                renamed.id(), update(renamed, "Renamed", "original-name", null, "SET", replacement), actor);
        assertThat(setLogo.logoAssetId()).isEqualTo(replacement);
        BrandView removed =
                service.update(setLogo.id(), update(setLogo, "Renamed", "original-name", null, "REMOVE", null), actor);
        assertThat(removed.logoAssetId()).isNull();
        assertThatThrownBy(() ->
                        service.update(removed.id(), update(created, "Stale", "stale", null, "KEEP", null), actor))
                .isInstanceOfSatisfying(
                        BrandException.class,
                        exception -> assertThat(exception.code()).isEqualTo("BRAND_VERSION_CONFLICT"));
        assertThatThrownBy(() -> service.delete(removed.id(), created.version()))
                .isInstanceOf(BrandException.class);
        service.delete(removed.id(), removed.version());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM brands WHERE id = ?", Integer.class, removed.id()))
                .isZero();
    }

    @Test
    void deletesUnreferencedBrandsInEveryStatusAndVisibilityCombination() {
        for (String status : List.of("ACTIVE", "INACTIVE")) {
            for (String visibility : List.of("PUBLIC", "PRIVATE")) {
                BrandView brand =
                        create("Deletable " + UUID.randomUUID(), status, visibility, null, null, UUID.randomUUID());
                service.delete(brand.id(), brand.version());
                assertThat(jdbc.queryForObject("SELECT count(*) FROM brands WHERE id = ?", Integer.class, brand.id()))
                        .isZero();
            }
        }
    }

    @Test
    void codePointLimitsAcceptSupplementaryCharactersAndRejectOverlongInput() {
        String hundred = "😀".repeat(100);
        assertThat(create(hundred, null, null, "emoji-brand", null, UUID.randomUUID())
                        .name())
                .hasSize(200);
        assertThatThrownBy(() -> create("😀".repeat(101), null, null, null, null, UUID.randomUUID()))
                .isInstanceOf(BrandException.class);
        assertThatThrownBy(() -> create("Too Long", null, null, "s".repeat(101), null, UUID.randomUUID()))
                .isInstanceOf(BrandException.class);
        assertThatThrownBy(() -> service.create(
                        new BrandService.Create("Description", "description", "x".repeat(4001), null, null, null),
                        UUID.randomUUID()))
                .isInstanceOf(BrandException.class);
    }

    @Test
    void concurrentCaselessDuplicateCreatesCommitExactlyOneRow() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> concurrentCreate(start, "Concurrent Brand", "concurrent-a"));
            var second = executor.submit(() -> concurrentCreate(start, "CONCURRENT BRAND", "concurrent-b"));
            int successes = (first.get(20, TimeUnit.SECONDS) ? 1 : 0) + (second.get(20, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(successes).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM brands", Integer.class))
                    .isEqualTo(1);
        }
    }

    @Test
    void concurrentSlugDuplicateCreatesCommitExactlyOneRow() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> concurrentCreate(start, "Concurrent Slug One", "same-slug"));
            var second = executor.submit(() -> concurrentCreate(start, "Concurrent Slug Two", "same-slug"));
            int successes = (first.get(20, TimeUnit.SECONDS) ? 1 : 0) + (second.get(20, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(successes).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM brands", Integer.class))
                    .isEqualTo(1);
        }
    }

    @Test
    void concurrentUpdatesToOneFoldedNameCommitOneAndKeepLoserRow() throws Exception {
        UUID actor = UUID.randomUUID();
        BrandView first = create("Update Race First", null, null, "update-race-first", null, actor);
        BrandView second = create("Update Race Second", null, null, "update-race-second", null, actor);
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var left = executor.submit(() -> concurrentUpdate(start, first, "Shared Update Race", first.slug()));
            var right = executor.submit(() -> concurrentUpdate(start, second, "SHARED UPDATE RACE", second.slug()));
            int successes = (left.get(20, TimeUnit.SECONDS) ? 1 : 0) + (right.get(20, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(successes).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM brands WHERE lower(name) = lower(?)",
                        Integer.class,
                        "shared update race"))
                .isEqualTo(1);
        List<BrandView> stored = List.of(service.get(first.id()), service.get(second.id()));
        assertThat(stored.stream().filter(brand -> brand.name().equalsIgnoreCase("Shared Update Race")))
                .hasSize(1);
        assertThat(stored.stream().filter(brand -> brand.name().startsWith("Update Race")))
                .hasSize(1);
    }

    @Test
    void concurrentUpdatesToOneSlugCommitOne() throws Exception {
        UUID actor = UUID.randomUUID();
        BrandView first = create("Slug Race First", null, null, "slug-race-first", null, actor);
        BrandView second = create("Slug Race Second", null, null, "slug-race-second", null, actor);
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var left = executor.submit(() -> concurrentUpdate(start, first, first.name(), "shared-update-slug"));
            var right = executor.submit(() -> concurrentUpdate(start, second, second.name(), "shared-update-slug"));
            int successes = (left.get(20, TimeUnit.SECONDS) ? 1 : 0) + (right.get(20, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(successes).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM brands WHERE slug = ?", Integer.class, "shared-update-slug"))
                .isEqualTo(1);
    }

    @Test
    void concurrentUpdatesToOneBrandUseTheExpectedVersionPredicate() throws Exception {
        UUID originalActor = UUID.randomUUID();
        UUID firstActor = UUID.randomUUID();
        UUID secondActor = UUID.randomUUID();
        BrandView created = create("One Row Concurrent Update", null, null, "one-row-update", null, originalActor);
        persistence.barrierNextTwoMutations();
        CyclicBarrier start = new CyclicBarrier(2);
        String firstName = "One Row Update A";
        String secondName = "One Row Update B";
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> concurrentMutation(
                    start,
                    () -> service.update(
                            created.id(), update(created, firstName, created.slug(), null, "KEEP", null), firstActor)));
            var second = executor.submit(() -> concurrentMutation(
                    start,
                    () -> service.update(
                            created.id(),
                            update(created, secondName, created.slug(), null, "KEEP", null),
                            secondActor)));
            assertOneMutationWins(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }
        BrandView stored = service.get(created.id());
        assertThat(stored.name()).isIn(firstName, secondName);
        assertThat(stored.version()).isEqualTo(created.version() + 1);
        assertThat(stored.updatedBy()).isEqualTo(stored.name().equals(firstName) ? firstActor : secondActor);
    }

    @Test
    void concurrentUpdateAndDeleteOfOneBrandUseTheExpectedVersionPredicate() throws Exception {
        UUID actor = UUID.randomUUID();
        BrandView created = create("One Row Update Delete", null, null, "one-row-update-delete", null, actor);
        persistence.barrierNextTwoMutations();
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var updateAttempt = executor.submit(() -> concurrentMutation(
                    start,
                    () -> service.update(
                            created.id(),
                            update(created, "Updated Before Delete", created.slug(), null, "KEEP", null),
                            actor)));
            var deleteAttempt = executor.submit(
                    () -> concurrentMutation(start, () -> service.delete(created.id(), created.version())));
            assertOneMutationWins(updateAttempt.get(20, TimeUnit.SECONDS), deleteAttempt.get(20, TimeUnit.SECONDS));
        }
        Integer rows = jdbc.queryForObject("SELECT count(*) FROM brands WHERE id = ?", Integer.class, created.id());
        assertThat(rows).isIn(0, 1);
        if (rows == 1) {
            BrandView stored = service.get(created.id());
            assertThat(stored.name()).isEqualTo("Updated Before Delete");
            assertThat(stored.version()).isEqualTo(created.version() + 1);
            assertThat(stored.updatedBy()).isEqualTo(actor);
        }
    }

    @Test
    void simultaneousNoopUpdatesBothValidateWithoutChangingVersionOrAudit() throws Exception {
        UUID actor = UUID.randomUUID();
        BrandView created = create("Concurrent Noop", "ACTIVE", "PUBLIC", "concurrent-noop", null, actor);
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> concurrentNoop(start, created, actor));
            var second = executor.submit(() -> concurrentNoop(start, created, actor));
            assertThat(first.get(20, TimeUnit.SECONDS).version()).isEqualTo(created.version());
            assertThat(second.get(20, TimeUnit.SECONDS).version()).isEqualTo(created.version());
        }
        BrandView stored = service.get(created.id());
        assertThat(stored.version()).isEqualTo(created.version());
        assertThat(stored.updatedAt()).isEqualTo(created.updatedAt());
        assertThat(stored.updatedBy()).isEqualTo(created.updatedBy());
    }

    @Test
    void noOpHttpUpdateReturnsVersionConflictWhenRealUpdateCommitsBeforeValidation() throws Exception {
        UUID actor = UUID.randomUUID();
        BrandView created = create("Optimistic Race", "ACTIVE", "PUBLIC", "optimistic-race", null, actor);
        MockMvc mvc = brandMvc();
        persistence.pauseNextSave();
        try (var executor = Executors.newSingleThreadExecutor()) {
            var noOp = executor.submit(() -> noOpUpdate(mvc, created, actor));
            assertThat(persistence.awaitPaused()).isTrue();
            BrandView committed = service.update(
                    created.id(), update(created, "Committed Update", created.slug(), null, "KEEP", null), actor);
            assertThat(committed.version()).isEqualTo(created.version() + 1);
            persistence.releasePausedSave();
            MvcResult result;
            try {
                result = noOp.get(10, TimeUnit.SECONDS);
            } catch (ExecutionException failure) {
                throw new AssertionError("The HTTP request should return a mapped conflict response.", failure);
            }
            assertThat(result.getResponse().getStatus()).isEqualTo(409);
            assertThat(result.getResponse().getContentAsString()).contains("BRAND_VERSION_CONFLICT");
            assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        } finally {
            persistence.releasePausedSave();
        }
        BrandView stored = service.get(created.id());
        assertThat(stored.name()).isEqualTo("Committed Update");
        assertThat(stored.version()).isEqualTo(created.version() + 1);
    }

    @Test
    void noOpHttpUpdateValidatesBeforeConcurrentRealWrite() throws Exception {
        UUID actor = UUID.randomUUID();
        UUID laterActor = UUID.randomUUID();
        BrandView created = create("Noop Before Update", "ACTIVE", "PUBLIC", "noop-before-update", null, actor);
        persistence.pauseNextSave();
        try (var executor = Executors.newSingleThreadExecutor()) {
            var realUpdate = executor.submit(() -> service.update(
                    created.id(),
                    update(created, "Updated After Noop", created.slug(), null, "KEEP", null),
                    laterActor));
            assertThat(persistence.awaitPaused()).isTrue();
            MvcResult noOp = noOpUpdate(brandMvc(), created, actor);
            assertThat(noOp.getResponse().getStatus()).isEqualTo(200);
            assertThat(noOp.getResponse().getContentAsString())
                    .contains("\"version\":" + created.version())
                    .contains(created.updatedBy().toString());
            persistence.releasePausedSave();
            assertThat(realUpdate.get(10, TimeUnit.SECONDS).version()).isEqualTo(created.version() + 1);
        } finally {
            persistence.releasePausedSave();
        }
        BrandView stored = service.get(created.id());
        assertThat(stored.name()).isEqualTo("Updated After Noop");
        assertThat(stored.version()).isEqualTo(created.version() + 1);
        assertThat(stored.updatedBy()).isEqualTo(laterActor);
    }

    private boolean concurrentCreate(CyclicBarrier start, String name, String slug) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            create(name, null, null, slug, null, UUID.randomUUID());
            return true;
        } catch (DataIntegrityViolationException conflict) {
            return false;
        }
    }

    private BrandView concurrentNoop(CyclicBarrier start, BrandView brand, UUID actor) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        return service.update(
                brand.id(), update(brand, brand.name(), brand.slug(), brand.description(), "KEEP", null), actor);
    }

    private MutationOutcome concurrentMutation(CyclicBarrier start, Runnable mutation) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            mutation.run();
            return new MutationOutcome(true, null);
        } catch (RuntimeException failure) {
            return new MutationOutcome(false, failure);
        }
    }

    private static void assertOneMutationWins(MutationOutcome first, MutationOutcome second) {
        assertThat((first.committed() ? 1 : 0) + (second.committed() ? 1 : 0)).isEqualTo(1);
        RuntimeException loser = first.committed() ? second.failure() : first.failure();
        Throwable conflict = rootCause(loser);
        if (conflict instanceof BrandException brandException) {
            assertThat(brandException.code()).isEqualTo("BRAND_VERSION_CONFLICT");
        } else {
            assertThat(conflict.getClass().getSimpleName()).containsAnyOf("Optimistic", "Stale");
        }
    }

    private MockMvc brandMvc() {
        return MockMvcBuilders.standaloneSetup(new BrandController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private MvcResult noOpUpdate(MockMvc mvc, BrandView brand, UUID actor) throws Exception {
        String body = "{\"name\":\"" + brand.name() + "\",\"slug\":\"" + brand.slug()
                + "\",\"description\":" + (brand.description() == null ? "null" : "\"" + brand.description() + "\"")
                + ",\"logoAction\":\"KEEP\",\"status\":\"" + brand.status()
                + "\",\"visibility\":\"" + brand.visibility() + "\",\"expectedVersion\":" + brand.version() + "}";
        Instant issuedAt = Instant.now();
        var jwt = new Jwt(
                "brand-test-token",
                issuedAt,
                issuedAt.plusSeconds(60),
                Map.of("alg", "RS256"),
                Map.of("sub", actor.toString()));
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                                "/api/admin/brands/" + brand.id())
                        .principal(new JwtAuthenticationToken(jwt))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();
    }

    private record MutationOutcome(boolean committed, RuntimeException failure) {}

    private boolean concurrentUpdate(CyclicBarrier start, BrandView brand, String name, String slug) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            service.update(brand.id(), update(brand, name, slug, brand.description(), "KEEP", null), UUID.randomUUID());
            return true;
        } catch (DataIntegrityViolationException conflict) {
            return false;
        }
    }

    private BrandView create(String name, String status, String visibility, String slug, UUID logo, UUID actor) {
        return service.create(new BrandService.Create(name, slug, null, logo, status, visibility), actor);
    }

    private static BrandService.Update update(
            BrandView brand, String name, String slug, String description, String action, UUID logo) {
        return new BrandService.Update(
                name, slug, description, action, logo, brand.status(), brand.visibility(), brand.version());
    }

    private static BrandService.Query query(
            int page, int size, String q, String status, String visibility, String sort, String direction) {
        return new BrandService.Query(page, size, q, status, visibility, sort, direction);
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable current = failure;
        while (current.getCause() != null && current.getCause() != current) current = current.getCause();
        return current;
    }

    @TestConfiguration
    static class BarrierConfiguration {
        @Bean
        @Primary
        BarrierBrandPersistence barrierBrandPersistence(@Qualifier("jpaBrandPersistence") BrandPersistence delegate) {
            return new BarrierBrandPersistence(delegate);
        }
    }

    static class BarrierBrandPersistence implements BrandPersistence {
        private final BrandPersistence delegate;
        private final AtomicReference<SavePause> pause = new AtomicReference<>();
        private final AtomicReference<CyclicBarrier> mutationBarrier = new AtomicReference<>();

        BarrierBrandPersistence(BrandPersistence delegate) {
            this.delegate = delegate;
        }

        void pauseNextSave() {
            pause.set(new SavePause());
        }

        boolean awaitPaused() throws InterruptedException {
            SavePause current = pause.get();
            return current != null && current.entered.await(10, TimeUnit.SECONDS);
        }

        void releasePausedSave() {
            SavePause current = pause.get();
            if (current != null) current.release.countDown();
        }

        void barrierNextTwoMutations() {
            mutationBarrier.set(new CyclicBarrier(2));
        }

        private void awaitMutationBarrier() {
            CyclicBarrier current = mutationBarrier.get();
            if (current == null) return;
            try {
                current.await(10, TimeUnit.SECONDS);
                mutationBarrier.compareAndSet(current, null);
            } catch (Exception exception) {
                throw new IllegalStateException("Timed out waiting for competing Brand mutations.", exception);
            }
        }

        @Override
        public BrandPageData findPage(BrandFilter filter, int page, int size) {
            return delegate.findPage(filter, page, size);
        }

        @Override
        public java.util.Optional<BrandData> findById(UUID id) {
            return delegate.findById(id);
        }

        @Override
        public BrandData save(BrandData brand) {
            awaitMutationBarrier();
            SavePause current = pause.get();
            if (current != null && current.started.compareAndSet(false, true)) {
                current.entered.countDown();
                try {
                    if (!current.release.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to release the Brand save barrier.");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while waiting at the Brand save barrier.", exception);
                }
                pause.compareAndSet(current, null);
            }
            return delegate.save(brand);
        }

        @Override
        public void delete(BrandData brand) {
            awaitMutationBarrier();
            delegate.delete(brand);
        }

        @Override
        public java.util.Set<String> findExistingSlugs(List<String> slugs) {
            return delegate.findExistingSlugs(slugs);
        }

        private static final class SavePause {
            private final java.util.concurrent.atomic.AtomicBoolean started =
                    new java.util.concurrent.atomic.AtomicBoolean();
            private final CountDownLatch entered = new CountDownLatch(1);
            private final CountDownLatch release = new CountDownLatch(1);
        }
    }
}
