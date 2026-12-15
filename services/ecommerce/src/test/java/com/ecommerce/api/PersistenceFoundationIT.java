package com.ecommerce.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.category.adapter.persistence.CategoryEntity;
import com.ecommerce.api.category.application.model.CategoryView;
import com.ecommerce.api.category.application.service.CategoryService;
import com.ecommerce.api.generated.jooq.tables.Categories;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;

@SpringBootTest
@Testcontainers
class PersistenceFoundationIT {
    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DSLContext dsl;

    @Autowired
    EntityManager entityManager;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    CategoryService categoryService;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @AfterEach
    void removeFixture() {
        jdbc.execute("TRUNCATE TABLE categories CASCADE");
        jdbc.update("UPDATE category_structure_state SET revision = 0 WHERE singleton_id = 1");
    }

    @Test
    void migratesCategoryTablesAndAppliesOptimisticStructureRevision() {
        var actor = java.util.UUID.randomUUID();
        var first = categoryService.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        "Đồ uống", null, null, null, null, null, null),
                actor);
        var second = categoryService.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        "Đồ ăn", null, null, null, null, null, null),
                actor);
        assertThat(first.slug()).isEqualTo("do-uong");
        assertThat(first.status()).isEqualTo("INACTIVE");
        assertThat(first.visibility()).isEqualTo("PRIVATE");
        assertThat(second.structureRevision()).isEqualTo(first.structureRevision() + 1);

        var reordered = categoryService.reorder(
                new com.ecommerce.api.category.application.model.CategoryReorderRequest(
                        null, java.util.List.of(second.id(), first.id()), second.structureRevision()),
                actor);
        assertThat(reordered.structureRevision()).isEqualTo(second.structureRevision() + 1);
        assertThat(categoryService.get(second.id()).displayOrder()).isZero();
    }

    @Test
    void jpaFlushMakesPendingCategoryVisibleToJooq() {
        var id = java.util.UUID.randomUUID();
        var actor = java.util.UUID.randomUUID();
        var now = Instant.now();
        var categories = Categories.CATEGORIES;

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var entity = CategoryEntity.create(
                    id, null, "Pending", "pending-jooq-flush", null, null, "INACTIVE", "PRIVATE", 0, now, actor);
            entityManager.persist(entity);

            assertThat(entityManager.contains(entity)).isTrue();
            assertThat(dsl.fetchExists(DSL.selectOne().from(categories).where(categories.ID.eq(id))))
                    .isFalse();

            entityManager.flush();

            var row = dsl.select(categories.NAME, categories.VERSION)
                    .from(categories)
                    .where(categories.ID.eq(id))
                    .fetchOne();
            assertThat(row).isNotNull();
            assertThat(row.get(categories.NAME)).isEqualTo("Pending");
            assertThat(row.get(categories.VERSION)).isZero();
            assertThat(entity.version()).isZero();
        });
    }

    @Test
    void jooqMutationRollsBackWithJpaTransaction() {
        var id = java.util.UUID.randomUUID();
        var actor = java.util.UUID.randomUUID();
        var categories = Categories.CATEGORIES;
        var existing = categoryService.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        "Rollback Before", null, null, null, null, null, null),
                actor);

        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    entityManager.persist(category(id, "Rollback JPA", "rollback-jpa", actor));
                    entityManager.flush();
                    assertThat(dsl.update(categories)
                                    .set(categories.NAME, "Rollback jOOQ")
                                    .where(categories
                                            .ID
                                            .eq(existing.id())
                                            .and(categories.VERSION.eq(existing.version())))
                                    .execute())
                            .isEqualTo(1);
                    throw new DeliberateRollback();
                }))
                .isInstanceOf(DeliberateRollback.class);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories WHERE id = ?", Integer.class, id))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT name FROM categories WHERE id = ?", String.class, existing.id()))
                .isEqualTo("Rollback Before");
        assertThat(jdbc.queryForObject("SELECT version FROM categories WHERE id = ?", Long.class, existing.id()))
                .isEqualTo(existing.version());
    }

    @Test
    void jooqMutationCommitsWithJpaTransaction() {
        var id = java.util.UUID.randomUUID();
        var actor = java.util.UUID.randomUUID();
        var categories = Categories.CATEGORIES;

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            entityManager.persist(category(id, "Commit JPA", "commit-jpa", actor));
            entityManager.flush();
            dsl.update(categories)
                    .set(categories.NAME, "Commit jOOQ")
                    .where(categories.ID.eq(id))
                    .execute();
        });

        assertThat(jdbc.queryForObject("SELECT name FROM categories WHERE id = ?", String.class, id))
                .isEqualTo("Commit jOOQ");
    }

    @Test
    void refreshAfterJooqVersionedMutationPreventsStaleJpaWrite() {
        var actor = java.util.UUID.randomUUID();
        var created = categoryService.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        "Versioned Category", null, null, null, null, null, null),
                actor);
        var categories = Categories.CATEGORIES;

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var managed = entityManager.find(CategoryEntity.class, created.id());
            assertThat(dsl.update(categories)
                            .set(categories.NAME, "SQL Refreshed")
                            .set(categories.VERSION, categories.VERSION.add(1L))
                            .where(categories.ID.eq(created.id()).and(categories.VERSION.eq(managed.version())))
                            .execute())
                    .isEqualTo(1);

            entityManager.refresh(managed);

            assertThat(managed.name()).isEqualTo("SQL Refreshed");
            assertThat(managed.version()).isEqualTo(created.version() + 1);
        });

        var stale = new TransactionTemplate(transactionManager)
                .execute(status -> entityManager.find(CategoryEntity.class, created.id()));
        Integer staleSqlUpdates = new TransactionTemplate(transactionManager)
                .execute(status -> dsl.update(categories)
                        .set(categories.NAME, "Stale SQL")
                        .set(categories.VERSION, categories.VERSION.add(1L))
                        .where(categories.ID.eq(created.id()).and(categories.VERSION.eq(created.version())))
                        .execute());
        assertThat(staleSqlUpdates).isZero();
        assertThat(jdbc.queryForObject("SELECT name FROM categories WHERE id = ?", String.class, created.id()))
                .isEqualTo("SQL Refreshed");
        assertThat(jdbc.queryForObject("SELECT version FROM categories WHERE id = ?", Long.class, created.id()))
                .isEqualTo(stale.version());
        stale.update(
                "Stale JPA Write",
                stale.slug(),
                stale.description(),
                stale.imageAssetId(),
                stale.status(),
                stale.visibility(),
                Instant.now(),
                actor);
        Integer winningSqlUpdates = new TransactionTemplate(transactionManager)
                .execute(status -> dsl.update(categories)
                        .set(categories.NAME, "SQL Wins")
                        .set(categories.VERSION, categories.VERSION.add(1L))
                        .where(categories.ID.eq(created.id()).and(categories.VERSION.eq(stale.version())))
                        .execute());
        assertThat(winningSqlUpdates).isEqualTo(1);

        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    entityManager.merge(stale);
                    entityManager.flush();
                }))
                .isInstanceOfAny(
                        OptimisticLockException.class,
                        org.springframework.orm.ObjectOptimisticLockingFailureException.class);

        assertThat(jdbc.queryForObject("SELECT name FROM categories WHERE id = ?", String.class, created.id()))
                .isEqualTo("SQL Wins");
    }

    @Test
    void preservesCategoryVersionsAndEnforcesHierarchyCommands() {
        var actor = java.util.UUID.randomUUID();
        var otherActor = java.util.UUID.randomUUID();
        var root = categoryService.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        "Đồ uống", null, "  ", java.util.UUID.randomUUID(), null, Status.ACTIVE, Visibility.PUBLIC),
                actor);
        var destination = categoryService.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        "Thực phẩm", null, null, null, null, Status.ACTIVE, Visibility.PUBLIC),
                actor);
        var child = categoryService.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        "Cà phê", null, null, null, root.id(), Status.ACTIVE, Visibility.PUBLIC),
                actor);

        var snapshot = categoryService.snapshot();
        var childNode = snapshot.categories().stream()
                .filter(node -> node.category().id().equals(child.id()))
                .findFirst()
                .orElseThrow();
        assertThat(childNode.depth()).isEqualTo(2);
        assertThat(childNode.effectivelyVisible()).isTrue();

        assertThatThrownBy(() -> categoryService.move(
                        root.id(),
                        new com.ecommerce.api.category.application.model.CategoryMoveRequest(
                                child.id(), root.version(), snapshot.structureRevision()),
                        otherActor))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo("INVALID_CATEGORY_HIERARCHY"));

        var unchanged = categoryService.update(
                root.id(),
                new com.ecommerce.api.category.application.model.CategoryUpdateRequest(
                        root.name(),
                        root.slug(),
                        null,
                        com.ecommerce.api.category.application.model.CategoryImageAction.KEEP,
                        null,
                        Status.valueOf(root.status()),
                        Visibility.valueOf(root.visibility()),
                        root.version()),
                actor);
        assertThat(unchanged.version()).isEqualTo(root.version());
        assertThat(unchanged.updatedAt()).isEqualTo(root.updatedAt());

        var moved = categoryService.move(
                child.id(),
                new com.ecommerce.api.category.application.model.CategoryMoveRequest(
                        destination.id(), child.version(), snapshot.structureRevision()),
                otherActor);
        assertThat(moved.category().parentId()).isEqualTo(destination.id());
        assertThat(moved.category().updatedBy()).isEqualTo(otherActor);
        assertThat(categoryService.get(root.id()).imageAssetId()).isEqualTo(root.imageAssetId());

        assertThatThrownBy(() -> categoryService.move(
                        root.id(),
                        new com.ecommerce.api.category.application.model.CategoryMoveRequest(
                                java.util.UUID.randomUUID(), root.version(), moved.structureRevision()),
                        actor))
                .isInstanceOf(com.ecommerce.api.shared.error.BusinessException.class)
                .hasMessageContaining("not found");

        categoryService.delete(
                child.id(),
                new com.ecommerce.api.category.application.model.CategoryDeleteRequest(
                        moved.category().version(), moved.structureRevision()),
                otherActor);
        assertThatThrownBy(() -> categoryService.get(child.id()))
                .isInstanceOf(com.ecommerce.api.shared.error.BusinessException.class);
    }

    @Test
    void concurrentCreatesAppendUniqueRootOrderAndAdvanceRevisionOncePerCreate() throws Exception {
        var actor = java.util.UUID.randomUUID();
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                start.await();
                return categoryService.create(
                        new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                                "First", null, null, null, null, null, null),
                        actor);
            });
            var second = pool.submit(() -> {
                start.await();
                return categoryService.create(
                        new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                                "Second", null, null, null, null, null, null),
                        actor);
            });
            start.countDown();
            var results = java.util.List.of(first.get(), second.get());
            assertThat(results).extracting(CategoryView::displayOrder).containsExactlyInAnyOrder(0, 1);
            assertThat(jdbc.queryForObject(
                            "SELECT revision FROM category_structure_state WHERE singleton_id = 1", Long.class))
                    .isEqualTo(2L);
        } finally {
            pool.shutdownNow();
        }
    }

    private CategoryEntity category(UUID id, String name, String slug, UUID actor) {
        return CategoryEntity.create(id, null, name, slug, null, null, "INACTIVE", "PRIVATE", 0, Instant.now(), actor);
    }

    private static final class DeliberateRollback extends RuntimeException {}
}
