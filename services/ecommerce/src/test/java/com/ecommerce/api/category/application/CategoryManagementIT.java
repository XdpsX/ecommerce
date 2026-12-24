package com.ecommerce.api.category.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.category.adapter.persistence.CategoryJpaRepository;
import com.ecommerce.api.category.adapter.persistence.CategoryQueryRepository;
import com.ecommerce.api.category.adapter.web.CategoryController;
import com.ecommerce.api.category.application.model.CategoryData;
import com.ecommerce.api.category.application.model.CategoryImageAction;
import com.ecommerce.api.category.application.model.CategoryStructureResult;
import com.ecommerce.api.category.application.service.CategoryService;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.GlobalExceptionHandler;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;

@SpringBootTest
@Testcontainers
class CategoryManagementIT {
    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CategoryService service;

    @Autowired
    PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    CategoryJpaRepository categories;

    @MockitoSpyBean
    CategoryQueryRepository categoryQueries;

    private final CategoryRepositoryBarrier barrier = new CategoryRepositoryBarrier();

    @BeforeEach
    void installBarriers() {
        doAnswer(invocation -> {
                    var result = invocation.callRealMethod();
                    barrier.afterFindAll();
                    return result;
                })
                .when(categories)
                .findAllData();
        doAnswer(invocation -> {
                    barrier.beforeSave();
                    return invocation.callRealMethod();
                })
                .when(categories)
                .saveCategoryAndFlush(any(CategoryData.class));
        doAnswer(invocation -> {
                    if (barrier.beforeCompareAndAdvance()) return false;
                    return invocation.callRealMethod();
                })
                .when(categoryQueries)
                .compareAndAdvanceStructureRevision(anyLong());
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("category.max-depth", () -> "11");
    }

    @AfterEach
    void clearCategories() {
        barrier.clearBarriers();
        jdbc.update("DELETE FROM categories");
        jdbc.update("UPDATE category_structure_state SET revision = 0 WHERE singleton_id = 1");
    }

    @Test
    void assignmentRequiresCallerTransactionAndRejectsInactiveAncestorButAllowsPrivateActiveChain() {
        UUID actor = UUID.randomUUID();
        CategoryData activePrivate = create("Active private", null, actor, "ACTIVE", "PRIVATE");
        assertThatThrownBy(() -> service.requireAssignable(activePrivate.id()))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> service.requireAssignable(activePrivate.id()));

        CategoryData inactiveRoot = create("Inactive root", null, actor, "INACTIVE", "PUBLIC");
        CategoryData activeChild = create("Active child", inactiveRoot.id(), actor, "ACTIVE", "PUBLIC");
        assertThatThrownBy(() -> new TransactionTemplate(transactionManager)
                        .executeWithoutResult(status -> service.requireAssignable(activeChild.id())))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo("CATEGORY_NOT_ASSIGNABLE");

        CategoryData movedChild = create("Moved active child", null, actor, "ACTIVE", "PUBLIC");
        service.move(
                movedChild.id(),
                new com.ecommerce.api.category.application.model.CategoryMoveRequest(
                        inactiveRoot.id(), movedChild.version(), revision()),
                actor);
        assertThatThrownBy(() -> new TransactionTemplate(transactionManager)
                        .executeWithoutResult(status -> service.requireAssignable(movedChild.id())))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo("CATEGORY_NOT_ASSIGNABLE");
    }

    @Test
    void lookupIsPaginatedLiteralAndIncludesActivePrivateCategoryOnlyThroughActiveAncestors() {
        UUID actor = UUID.randomUUID();
        UUID shopId = insertShop(actor);
        CategoryData root = create("Active root %", null, actor, "ACTIVE", "PRIVATE");
        CategoryData child = create("Active child", root.id(), actor, "ACTIVE", "PUBLIC");
        CategoryData inactiveRoot = create("Inactive root", null, actor, "INACTIVE", "PUBLIC");
        create("Hidden active child", inactiveRoot.id(), actor, "ACTIVE", "PUBLIC");

        var first = service.lookup(
                shopId, actor, new com.ecommerce.api.category.application.model.CategoryLookupQuery(0, 1, null));
        assertThat(first.getTotalElements()).isEqualTo(2);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(first.getContent()).hasSize(1);

        var literalPercent = service.lookup(
                shopId, actor, new com.ecommerce.api.category.application.model.CategoryLookupQuery(0, 20, "%"));
        assertThat(literalPercent.getContent()).extracting(item -> item.id()).containsExactly(root.id());
        var childResult = service.lookup(
                shopId,
                actor,
                new com.ecommerce.api.category.application.model.CategoryLookupQuery(
                        0, 20, child.id().toString()));
        assertThat(childResult.getContent())
                .extracting(item -> item.breadcrumb())
                .containsExactly(List.of("Active root %", "Active child"));
        var noMatch = service.lookup(
                shopId,
                actor,
                new com.ecommerce.api.category.application.model.CategoryLookupQuery(0, 20, "no matching category"));
        assertThat(noMatch.getContent()).isEmpty();
        assertThat(noMatch.getTotalElements()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shops WHERE id = ?", Integer.class, shopId))
                .isEqualTo(1);
    }

    @Test
    void assignmentKeepsCategorySingletonLockUntilCallerTransactionEnds() throws Exception {
        UUID actor = UUID.randomUUID();
        CategoryData category = create("Lock held", null, actor, "ACTIVE", "PUBLIC");
        var assignmentReturned = new CountDownLatch(1);
        var releaseAssignment = new CountDownLatch(1);
        var updateStarted = new CountDownLatch(1);
        var assignmentFailure = new AtomicReference<Throwable>();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var assignment =
                    pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                        try {
                            service.requireAssignable(category.id());
                            assignmentReturned.countDown();
                            await(releaseAssignment);
                        } catch (Throwable failure) {
                            assignmentFailure.set(failure);
                            assignmentReturned.countDown();
                            throw failure;
                        }
                    }));
            assertThat(assignmentReturned.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(assignmentFailure.get()).isNull();

            var update = pool.submit(() -> {
                updateStarted.countDown();
                return service.update(
                        category.id(),
                        new com.ecommerce.api.category.application.model.CategoryUpdateRequest(
                                category.name(),
                                category.slug(),
                                category.description(),
                                CategoryImageAction.KEEP,
                                null,
                                Status.INACTIVE,
                                Visibility.valueOf(category.visibility()),
                                category.version()),
                        actor);
            });
            assertThat(updateStarted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> update.get(250, TimeUnit.MILLISECONDS))
                    .isInstanceOf(java.util.concurrent.TimeoutException.class);
            releaseAssignment.countDown();
            assignment.get(5, TimeUnit.SECONDS);
            assertThat(update.get(5, TimeUnit.SECONDS).status()).isEqualTo("INACTIVE");
        } finally {
            releaseAssignment.countDown();
        }
    }

    @Test
    void rolledBackAssignmentTransactionReleasesCategoryLockForNextWrite() {
        UUID actor = UUID.randomUUID();
        CategoryData category = create("Rollback lock", null, actor, "ACTIVE", "PUBLIC");
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            service.requireAssignable(category.id());
            status.setRollbackOnly();
        });

        var updated = service.update(
                category.id(),
                new com.ecommerce.api.category.application.model.CategoryUpdateRequest(
                        category.name(),
                        category.slug(),
                        category.description(),
                        CategoryImageAction.KEEP,
                        null,
                        Status.INACTIVE,
                        Visibility.valueOf(category.visibility()),
                        category.version()),
                actor);
        assertThat(updated.status()).isEqualTo("INACTIVE");
    }

    @Test
    void rejectsEmptyGeneratedSlugAtHttpBoundaryWithoutWriting() throws Exception {
        UUID actor = UUID.randomUUID();
        Instant now = Instant.now();
        var authentication = new JwtAuthenticationToken(new Jwt(
                "category-test", now, now.plusSeconds(60), Map.of("alg", "RS256"), Map.of("sub", actor.toString())));
        var mvc = MockMvcBuilders.standaloneSetup(new CategoryController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(post("/api/admin/categories")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"!!!\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM categories", Integer.class))
                .isZero();
    }

    @Test
    void movingMiddleRootCompactsOnlyFollowingSiblingsAndPreservesEarlierAudit() {
        UUID actor = UUID.randomUUID();
        var first = create("First", null, actor);
        var middle = create("Middle", null, actor);
        var last = create("Last", null, actor);
        var destination = create("Destination", null, actor);

        var result = service.move(
                middle.id(),
                new com.ecommerce.api.category.application.model.CategoryMoveRequest(
                        destination.id(), middle.version(), revision()),
                actor);

        var firstAfter = service.get(first.id());
        var lastAfter = service.get(last.id());
        assertThat(firstAfter.displayOrder()).isZero();
        assertThat(firstAfter.version()).isEqualTo(first.version());
        assertThat(firstAfter.updatedAt()).isEqualTo(first.updatedAt());
        assertThat(firstAfter.updatedBy()).isEqualTo(first.updatedBy());
        assertThat(lastAfter.displayOrder()).isEqualTo(1);
        assertThat(lastAfter.version()).isEqualTo(last.version() + 1);
        assertThat(lastAfter.updatedBy()).isEqualTo(actor);
        assertThat(result.category().parentId()).isEqualTo(destination.id());
        assertThat(result.category().displayOrder()).isZero();
        assertThat(service.snapshot().categories())
                .extracting(node -> node.category().displayOrder())
                .containsExactly(0, 1, 2, 0);
    }

    @Test
    void detailAndListIncludeEffectiveVisibilityWithoutChangingStoredChildFlags() {
        UUID actor = UUID.randomUUID();
        var privateRoot = create("Private root", null, actor);
        var child = create("Public child", privateRoot.id(), actor, "ACTIVE", "PUBLIC");

        assertThat(service.get(child.id()).effectivelyVisible()).isFalse();
        var page = service.list(new com.ecommerce.api.category.application.model.CategoryListQuery(
                0, 20, null, null, null, null, false, null, null, null));
        var childFromList = page.getContent().stream()
                .filter(category -> category.id().equals(child.id()))
                .findFirst()
                .orElseThrow();
        assertThat(childFromList.effectivelyVisible()).isFalse();
        assertThat(childFromList.breadcrumb()).containsExactly("Private root", "Public child");
        assertThat(childFromList.status()).isEqualTo("ACTIVE");
        assertThat(childFromList.visibility()).isEqualTo("PUBLIC");
    }

    @Test
    void parentSearchPaginatesBreadcrumbMatchesAndExcludesTheEditedSubtree() {
        UUID actor = UUID.randomUUID();
        var root = create("Kitchen", null, actor);
        var moving = create("Cookware", root.id(), actor);
        var descendant = create("Pans", moving.id(), actor);
        create("Storage", root.id(), actor);

        var firstPage =
                service.parentCandidates(new com.ecommerce.api.category.application.model.CategoryParentCandidateQuery(
                        moving.id(), "Kitchen", 0, 1));

        assertThat(firstPage.getTotalElements()).isEqualTo(2);
        assertThat(firstPage.getTotalPages()).isEqualTo(2);
        assertThat(firstPage.getContent()).hasSize(1);
        assertThat(firstPage.getContent().getFirst().id()).isEqualTo(root.id());
        assertThat(firstPage.getContent().getFirst().breadcrumb()).containsExactly("Kitchen");
        var secondPage =
                service.parentCandidates(new com.ecommerce.api.category.application.model.CategoryParentCandidateQuery(
                        moving.id(), "Kitchen", 1, 1));
        assertThat(secondPage.getContent()).hasSize(1);
        assertThat(secondPage.getContent().getFirst().id()).isNotIn(moving.id(), descendant.id());
    }

    @Test
    void reorderRejectsUnknownParentEvenForAnEmptySiblingList() {
        assertThatThrownBy(() -> service.reorder(
                        new com.ecommerce.api.category.application.model.CategoryReorderRequest(
                                UUID.randomUUID(), List.of(), revision()),
                        UUID.randomUUID()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo("CATEGORY_NOT_FOUND"));
    }

    @Test
    void reorderAllowsExistingParentWithoutChildrenAndEmptyRootGroupAsNoOps() {
        UUID actor = UUID.randomUUID();
        var emptyRoot = service.reorder(
                new com.ecommerce.api.category.application.model.CategoryReorderRequest(null, List.of(), revision()),
                actor);
        assertThat(emptyRoot.structureRevision()).isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT revision FROM category_structure_state WHERE singleton_id = 1", Long.class))
                .isZero();

        var parent = create("Empty parent", null, actor);
        long beforeRevision = revision();
        var result = service.reorder(
                new com.ecommerce.api.category.application.model.CategoryReorderRequest(
                        parent.id(), List.of(), beforeRevision),
                actor);

        var parentAfter = categories.findDataById(parent.id()).orElseThrow();
        assertThat(result.structureRevision()).isEqualTo(beforeRevision);
        assertThat(parentAfter.version()).isEqualTo(parent.version());
        assertThat(parentAfter.updatedAt()).isEqualTo(parent.updatedAt());
        assertThat(parentAfter.updatedBy()).isEqualTo(parent.updatedBy());
        assertThat(revision()).isEqualTo(beforeRevision);
    }

    @Test
    void visibleStructureBatchReordersVisibleSlotsAndPreservesHiddenSiblingPosition() {
        UUID actor = UUID.randomUUID();
        var first = create("Visible A", null, actor, "ACTIVE", "PUBLIC");
        var hidden = create("Hidden X", null, actor, "INACTIVE", "PUBLIC");
        var second = create("Visible B", null, actor, "ACTIVE", "PUBLIC");

        var saved =
                service.saveStructure(
                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest(
                                revision(),
                                "EFFECTIVELY_VISIBLE",
                                List.of(
                                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                                .CategoryVersion(first.id(), first.version()),
                                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                                .CategoryVersion(second.id(), second.version())),
                                List.of(),
                                List.of(new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryStructureOrder(null, List.of(second.id(), first.id())))),
                        actor);

        assertThat(saved.categories())
                .extracting(node -> node.category().name())
                .containsExactly("Visible B", "Hidden X", "Visible A");
        assertThat(saved.categories())
                .extracting(node -> node.category().displayOrder())
                .containsExactly(0, 1, 2);
        assertThat(saved.structureRevision()).isEqualTo(revision());
        assertThat(categories.findDataById(hidden.id()).orElseThrow().version()).isEqualTo(hidden.version());
    }

    @Test
    void visibleStructureBatchRejectsWhenPublicationChangesTheEditedProjection() {
        UUID actor = UUID.randomUUID();
        var visible = create("Visible A", null, actor, "ACTIVE", "PUBLIC");
        var newlyVisible = create("Newly visible", null, actor, "INACTIVE", "PUBLIC");
        long expectedRevision = revision();
        service.update(
                newlyVisible.id(),
                new com.ecommerce.api.category.application.model.CategoryUpdateRequest(
                        newlyVisible.name(),
                        newlyVisible.slug(),
                        newlyVisible.description(),
                        CategoryImageAction.KEEP,
                        null,
                        Status.ACTIVE,
                        Visibility.PUBLIC,
                        newlyVisible.version()),
                actor);

        assertThat(revision()).isEqualTo(expectedRevision);
        assertThatThrownBy(() -> service.saveStructure(
                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest(
                                expectedRevision,
                                "EFFECTIVELY_VISIBLE",
                                List.of(
                                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                                .CategoryVersion(visible.id(), visible.version())),
                                List.of(),
                                List.of(new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryStructureOrder(null, List.of(visible.id())))),
                        actor))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo("CATEGORY_STRUCTURE_CONFLICT"));
    }

    @Test
    void structureBatchMovesIntoEmptyDestinationWithoutIncludingMovingCategoryAsItsOwnAnchor() {
        UUID actor = UUID.randomUUID();
        var destination = create("Empty destination", null, actor, "ACTIVE", "PUBLIC");
        var moving = create("Moving category", null, actor, "ACTIVE", "PUBLIC");

        var saved =
                service.saveStructure(
                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest(
                                revision(),
                                "EFFECTIVELY_VISIBLE",
                                List.of(
                                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                                .CategoryVersion(destination.id(), destination.version()),
                                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                                .CategoryVersion(moving.id(), moving.version())),
                                List.of(new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryStructureMove(moving.id(), destination.id(), null, null)),
                                List.of()),
                        actor);

        var moved = service.get(moving.id());
        assertThat(moved.parentId()).isEqualTo(destination.id());
        assertThat(moved.displayOrder()).isZero();
        assertThat(saved.categories())
                .filteredOn(node -> destination.id().equals(node.category().parentId()))
                .extracting(node -> node.category().displayOrder())
                .containsExactly(0);
    }

    @Test
    void structureBatchHonorsAnchorsAndKeepsDestinationOrdersContiguous() {
        UUID actor = UUID.randomUUID();
        var destination = create("Destination", null, actor);
        var first = create("First child", destination.id(), actor);
        var second = create("Second child", destination.id(), actor);
        var moving = create("Moving category", null, actor);

        service.saveStructure(
                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest(
                        revision(),
                        "ALL",
                        List.of(
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryVersion(destination.id(), destination.version()),
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryVersion(first.id(), first.version()),
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryVersion(second.id(), second.version()),
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryVersion(moving.id(), moving.version())),
                        List.of(
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryStructureMove(moving.id(), destination.id(), second.id(), null)),
                        List.of()),
                actor);

        var children = service.snapshot().categories().stream()
                .filter(node -> destination.id().equals(node.category().parentId()))
                .toList();
        assertThat(children)
                .extracting(node -> node.category().id())
                .containsExactly(first.id(), moving.id(), second.id());
        assertThat(children).extracting(node -> node.category().displayOrder()).containsExactly(0, 1, 2);
    }

    @Test
    void structureBatchAppliesValidParentAndChildInversionWhenDependencyIsMovedFirst() {
        UUID actor = UUID.randomUUID();
        var parent = create("Parent", null, actor);
        var child = create("Child", parent.id(), actor);

        var saved = service.saveStructure(
                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest(
                        revision(),
                        "ALL",
                        List.of(
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryVersion(parent.id(), parent.version()),
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryVersion(child.id(), child.version())),
                        List.of(
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryStructureMove(child.id(), null, null, null),
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryStructureMove(parent.id(), child.id(), null, null)),
                        List.of()),
                actor);

        assertThat(service.get(child.id()).parentId()).isNull();
        assertThat(service.get(parent.id()).parentId()).isEqualTo(child.id());
        assertThat(saved.categories())
                .filteredOn(node -> child.id().equals(node.category().parentId()))
                .extracting(node -> node.category().displayOrder())
                .containsExactly(0);
    }

    @Test
    void visibleStructureBatchAppliesParentAndChildInversionWithoutIntermediateSiblingAnchor() {
        UUID actor = UUID.randomUUID();
        var parent = create("Visible parent", null, actor, "ACTIVE", "PUBLIC");
        var child = create("Visible child", parent.id(), actor, "ACTIVE", "PUBLIC");

        var saved = service.saveStructure(
                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest(
                        revision(),
                        "EFFECTIVELY_VISIBLE",
                        List.of(
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryVersion(parent.id(), parent.version()),
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryVersion(child.id(), child.version())),
                        List.of(
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryStructureMove(child.id(), null, null, null),
                                new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                        .CategoryStructureMove(parent.id(), child.id(), null, null)),
                        List.of()),
                actor);

        assertThat(service.get(child.id()).parentId()).isNull();
        assertThat(service.get(parent.id()).parentId()).isEqualTo(child.id());
        assertThat(saved.categories())
                .filteredOn(node -> child.id().equals(node.category().parentId()))
                .extracting(node -> node.category().displayOrder())
                .containsExactly(0);
    }

    @Test
    void structureBatchRollsBackEveryMoveWhenAnyOperationCreatesACycle() {
        UUID actor = UUID.randomUUID();
        var first = create("Batch A", null, actor);
        var second = create("Batch B", null, actor);
        long beforeRevision = revision();
        List<CategoryData> before = categories.findAllData();

        assertThatThrownBy(() -> service.saveStructure(
                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest(
                                beforeRevision,
                                "ALL",
                                List.of(
                                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                                .CategoryVersion(first.id(), first.version()),
                                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                                .CategoryVersion(second.id(), second.version())),
                                List.of(
                                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                                .CategoryStructureMove(first.id(), second.id(), null, null),
                                        new com.ecommerce.api.category.application.model.CategoryStructureBatchRequest
                                                .CategoryStructureMove(second.id(), first.id(), null, null)),
                                List.of()),
                        actor))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo("INVALID_CATEGORY_HIERARCHY"));

        assertThat(categories.findAllData()).containsExactlyInAnyOrderElementsOf(before);
        assertThat(revision()).isEqualTo(beforeRevision);
    }

    @Test
    void snapshotExposesConfiguredDepthAndCreateRejectsBeyondItWithoutChangingTreeOrRevision() {
        UUID actor = UUID.randomUUID();
        CategoryData parent = null;
        for (int depth = 1; depth <= 11; depth++) {
            parent = create("Depth " + depth, parent == null ? null : parent.id(), actor);
        }
        CategoryData maximumDepth = parent;
        long beforeRevision = revision();
        assertThat(service.snapshot().maxDepth()).isEqualTo(11);

        assertThatThrownBy(() -> service.create(
                        new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                                "Depth 12", null, null, null, maximumDepth.id(), null, null),
                        actor))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo("CATEGORY_DEPTH_EXCEEDED"));

        assertThat(service.snapshot().categories()).hasSize(11);
        assertThat(revision()).isEqualTo(beforeRevision);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class))
                .isEqualTo(11);
    }

    @Test
    void rejectsMovingSubtreePastDepthLimitWithoutChangingAnyRowsOrRevision() {
        UUID actor = UUID.randomUUID();
        var source = create("Source", null, actor);
        var moving = create("Moving subtree", source.id(), actor);
        var descendant = create("Subtree descendant", moving.id(), actor);
        CategoryData destination = null;
        for (int depth = 1; depth <= 10; depth++) {
            destination = create("Destination depth " + depth, destination == null ? null : destination.id(), actor);
        }
        CategoryData deepestDestination = destination;
        List<CategoryData> before = categories.findAllData();
        long beforeRevision = revision();

        assertThatThrownBy(() -> service.move(
                        moving.id(),
                        new com.ecommerce.api.category.application.model.CategoryMoveRequest(
                                deepestDestination.id(), moving.version(), beforeRevision),
                        actor))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo("CATEGORY_DEPTH_EXCEEDED"));

        assertThat(categories.findAllData()).containsExactlyInAnyOrderElementsOf(before);
        assertThat(revision()).isEqualTo(beforeRevision);
        assertThat(service.get(moving.id()).parentId()).isEqualTo(source.id());
        assertThat(service.get(descendant.id()).parentId()).isEqualTo(moving.id());
    }

    @Test
    void listSortsBeforePaginationAndRejectsUnsupportedSortValuesOverHttp() throws Exception {
        UUID actor = UUID.randomUUID();
        create("Cedar", null, actor);
        create("Apple", null, actor);
        create("Birch", null, actor);

        var firstPage = service.list(new com.ecommerce.api.category.application.model.CategoryListQuery(
                0, 2, null, null, null, null, false, null, "name", "asc"));
        var secondPage = service.list(new com.ecommerce.api.category.application.model.CategoryListQuery(
                1, 2, null, null, null, null, false, null, "name", "asc"));

        assertThat(firstPage.getContent())
                .extracting(category -> category.name())
                .containsExactly("Apple", "Birch");
        assertThat(secondPage.getContent())
                .extracting(category -> category.name())
                .containsExactly("Cedar");
        var mvc = MockMvcBuilders.standaloneSetup(
                        new com.ecommerce.api.category.adapter.web.CategoryController(service))
                .setControllerAdvice(new com.ecommerce.api.shared.error.GlobalExceptionHandler())
                .build();
        mvc.perform(get("/api/admin/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
        mvc.perform(get("/api/admin/categories").param("sortBy", "createdAt;drop"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void listSearchTreatsLikeWildcardsAsLiteralText() {
        UUID actor = UUID.randomUUID();
        create("Type_A", null, actor);
        create("TypeXA", null, actor);
        create("Rate% item", null, actor);
        create("Rate percent item", null, actor);

        var underscore = service.list(new com.ecommerce.api.category.application.model.CategoryListQuery(
                0, 20, "_", null, null, null, false, null, "name", "asc"));
        var percent = service.list(new com.ecommerce.api.category.application.model.CategoryListQuery(
                0, 20, "%", null, null, null, false, null, "name", "asc"));

        assertThat(underscore.getContent())
                .extracting(category -> category.name())
                .containsExactly("Type_A");
        assertThat(percent.getContent()).extracting(category -> category.name()).containsExactly("Rate% item");
    }

    @Test
    void createExhaustsThreeStructureRetriesAndLeavesNoPartialCategoryOrRevision() {
        UUID actor = UUID.randomUUID();
        var existing = create("Existing", null, actor);
        long beforeRevision = revision();
        barrier.rejectNextCompareAndAdvanceCalls(3);

        assertThatThrownBy(() -> service.create(
                        new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                                "Never committed", null, null, null, null, null, null),
                        actor))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo("CATEGORY_STRUCTURE_CONFLICT"));

        assertThat(barrier.rejectedCompareAndAdvanceCalls()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class))
                .isEqualTo(1);
        assertThat(categories.findDataById(existing.id())).contains(existing);
        assertThat(revision()).isEqualTo(beforeRevision);
    }

    @Test
    void oppositeMovesValidatedAgainstSameRevisionCannotCreateCycle() throws Exception {
        UUID actor = UUID.randomUUID();
        var first = create("First", null, actor);
        var second = create("Second", null, actor);
        long expectedRevision = revision();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var moveFirst = pool.submit(() -> service.move(
                    first.id(),
                    new com.ecommerce.api.category.application.model.CategoryMoveRequest(
                            second.id(), first.version(), expectedRevision),
                    actor));
            var moveSecond = pool.submit(() -> service.move(
                    second.id(),
                    new com.ecommerce.api.category.application.model.CategoryMoveRequest(
                            first.id(), second.version(), expectedRevision),
                    actor));
            var outcomes = List.of(outcome(moveFirst), outcome(moveSecond));
            assertThat(outcomes.stream().filter(BusinessException.class::isInstance))
                    .hasSize(1);
            assertThat(outcomes.stream().filter(CategoryStructureResult.class::isInstance))
                    .hasSize(1);
        }

        var snapshot = service.snapshot();
        assertThat(snapshot.categories()).hasSize(2);
        assertThat(snapshot.categories())
                .allSatisfy(node -> assertThat(node.depth()).isBetween(1, 2));
        assertThat(snapshot.structureRevision()).isEqualTo(expectedRevision + 1);
    }

    @Test
    void concurrentCreatesForceCasRetryAndCommitBothAppends() throws Exception {
        UUID actor = UUID.randomUUID();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> create("Concurrent A", null, actor));
            var second = pool.submit(() -> create("Concurrent B", null, actor));
            var results = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertThat(results).extracting(CategoryData::displayOrder).containsExactlyInAnyOrder(0, 1);
        }
        assertThat(revision()).isEqualTo(2L);
    }

    @Test
    void staleConcurrentMetadataUpdateBecomesVersionConflict() throws Exception {
        UUID actor = UUID.randomUUID();
        var category = service.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        "Original", null, null, null, null, null, null),
                actor);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> service.update(
                    category.id(),
                    new com.ecommerce.api.category.application.model.CategoryUpdateRequest(
                            "Renamed A",
                            "original",
                            null,
                            CategoryImageAction.KEEP,
                            null,
                            Status.valueOf(category.status()),
                            Visibility.valueOf(category.visibility()),
                            category.version()),
                    actor));
            var second = pool.submit(() -> service.update(
                    category.id(),
                    new com.ecommerce.api.category.application.model.CategoryUpdateRequest(
                            "Renamed B",
                            "original",
                            null,
                            CategoryImageAction.KEEP,
                            null,
                            Status.valueOf(category.status()),
                            Visibility.valueOf(category.visibility()),
                            category.version()),
                    actor));
            var outcomes = List.of(outcome(first), outcome(second));
            assertThat(outcomes.stream().filter(BusinessException.class::isInstance))
                    .hasSize(1);
            assertThat(outcomes.stream()
                            .filter(com.ecommerce.api.category.application.model.CategoryView.class::isInstance))
                    .hasSize(1);
        }
        assertThat(service.get(category.id()).version()).isEqualTo(category.version() + 1);
    }

    @Test
    void deleteAndReorderAgainstSameRevisionCommitAtMostOneStructuralCommand() throws Exception {
        UUID actor = UUID.randomUUID();
        var first = create("First", null, actor);
        var second = create("Second", null, actor);
        var third = create("Third", null, actor);
        long expectedRevision = revision();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var delete = pool.submit(() -> {
                service.delete(
                        first.id(),
                        new com.ecommerce.api.category.application.model.CategoryDeleteRequest(
                                first.version(), expectedRevision),
                        actor);
                return "deleted";
            });
            var reorder = pool.submit(() -> service.reorder(
                    new com.ecommerce.api.category.application.model.CategoryReorderRequest(
                            null, List.of(third.id(), second.id(), first.id()), expectedRevision),
                    actor));
            var outcomes = new Object[] {outcome(delete), outcome(reorder)};
            assertThat(java.util.Arrays.stream(outcomes).filter(BusinessException.class::isInstance))
                    .hasSize(1);
            assertThat(revision()).isEqualTo(expectedRevision + 1);
        }

        var roots = service.snapshot().categories().stream()
                .filter(node -> node.category().parentId() == null)
                .map(node -> node.category().displayOrder())
                .sorted()
                .toList();
        assertThat(roots)
                .containsExactlyElementsOf(java.util.stream.IntStream.range(0, roots.size())
                        .boxed()
                        .toList());
        assertThat(roots).hasSizeBetween(2, 3);
    }

    @Test
    void createAndDeleteParentRaceCannotLeaveAnOrphanOrDeleteAParentWithNewChild() throws Exception {
        UUID actor = UUID.randomUUID();
        var parent = create("Parent", null, actor);
        long expectedRevision = revision();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var createChild = pool.submit(() -> service.create(
                    new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                            "Child", null, null, null, parent.id(), null, null),
                    actor));
            var deleteParent = pool.submit(() -> {
                service.delete(
                        parent.id(),
                        new com.ecommerce.api.category.application.model.CategoryDeleteRequest(
                                parent.version(), expectedRevision),
                        actor);
                return "deleted";
            });
            Object[] outcomes = {outcome(createChild), outcome(deleteParent)};
            assertThat(java.util.Arrays.stream(outcomes).filter(BusinessException.class::isInstance))
                    .hasSize(1);
            assertThat(revision()).isEqualTo(expectedRevision + 1);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class))
                .isIn(0, 2);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM categories WHERE id = ?", Integer.class, parent.id()) == 0) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class))
                    .isZero();
        } else {
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM categories WHERE parent_id = ?", Integer.class, parent.id()))
                    .isEqualTo(1);
        }
    }

    @Test
    void moveAndReorderAgainstSameRevisionCannotPersistBothPlans() throws Exception {
        UUID actor = UUID.randomUUID();
        var first = create("First", null, actor);
        var moving = create("Moving", null, actor);
        var destination = create("Destination", null, actor);
        long expectedRevision = revision();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var move = pool.submit(() -> service.move(
                    moving.id(),
                    new com.ecommerce.api.category.application.model.CategoryMoveRequest(
                            destination.id(), moving.version(), expectedRevision),
                    actor));
            var reorder = pool.submit(() -> service.reorder(
                    new com.ecommerce.api.category.application.model.CategoryReorderRequest(
                            null, List.of(destination.id(), moving.id(), first.id()), expectedRevision),
                    actor));
            Object[] outcomes = {outcome(move), outcome(reorder)};
            assertThat(java.util.Arrays.stream(outcomes).filter(BusinessException.class::isInstance))
                    .hasSize(1);
            assertThat(revision()).isEqualTo(expectedRevision + 1);
        }

        var tree = service.snapshot();
        var movingAfter = service.get(moving.id());
        if (movingAfter.parentId() == null) {
            var rootOrders = tree.categories().stream()
                    .filter(node -> node.category().parentId() == null)
                    .map(node -> node.category().displayOrder())
                    .sorted()
                    .toList();
            assertThat(rootOrders).containsExactly(0, 1, 2);
        } else {
            assertThat(movingAfter.parentId()).isEqualTo(destination.id());
            var rootOrders = tree.categories().stream()
                    .filter(node -> node.category().parentId() == null)
                    .map(node -> node.category().displayOrder())
                    .sorted()
                    .toList();
            assertThat(rootOrders).containsExactly(0, 1);
        }
    }

    @Test
    void snapshotRevisionAndRowsComeFromOneRepeatableReadSnapshot() throws Exception {
        UUID actor = UUID.randomUUID();
        create("Before snapshot", null, actor);
        long revisionBefore = revision();
        barrier.pauseNextFindAll();

        try (var pool = Executors.newSingleThreadExecutor()) {
            var snapshotFuture = pool.submit(service::snapshot);
            assertThat(barrier.awaitPausedRead()).isTrue();
            create("Committed during snapshot", null, actor);
            barrier.releasePausedRead();
            var snapshot = snapshotFuture.get(10, TimeUnit.SECONDS);
            assertThat(snapshot.structureRevision()).isEqualTo(revisionBefore);
            assertThat(snapshot.categories()).hasSize(1);
        } finally {
            barrier.releasePausedRead();
        }
    }

    private Object outcome(java.util.concurrent.Future<?> future) throws Exception {
        try {
            return future.get(10, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException exception) {
            return exception.getCause();
        }
    }

    private CategoryData create(String name, UUID parent, UUID actor) {
        var view = service.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        name, null, null, null, parent, null, null),
                actor);
        return categories.findDataById(view.id()).orElseThrow();
    }

    private UUID insertShop(UUID ownerId) {
        UUID shopId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update(
                "INSERT INTO shops (id, owner_id, name, slug, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                shopId,
                ownerId,
                "Lookup Shop",
                "lookup-" + shopId,
                java.sql.Timestamp.from(now),
                ownerId,
                java.sql.Timestamp.from(now),
                ownerId);
        return shopId;
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS))
                throw new IllegalStateException("Timed out waiting for test release.");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for test release.", exception);
        }
    }

    private CategoryData create(String name, UUID parent, UUID actor, String status, String visibility) {
        var view = service.create(
                new com.ecommerce.api.category.application.model.CategoryCreateRequest(
                        name,
                        null,
                        null,
                        null,
                        parent,
                        status == null ? null : Status.valueOf(status),
                        visibility == null ? null : Visibility.valueOf(visibility)),
                actor);
        return categories.findDataById(view.id()).orElseThrow();
    }

    private long revision() {
        return jdbc.queryForObject("SELECT revision FROM category_structure_state WHERE singleton_id = 1", Long.class);
    }

    static final class CategoryRepositoryBarrier {
        private final AtomicReference<CyclicBarrier> compareBarrier = new AtomicReference<>();
        private final AtomicInteger compareParticipants = new AtomicInteger();
        private final AtomicReference<CyclicBarrier> saveBarrier = new AtomicReference<>();
        private final AtomicInteger saveParticipants = new AtomicInteger();
        private final AtomicInteger forcedCompareFailures = new AtomicInteger();
        private final AtomicInteger rejectedCompareCalls = new AtomicInteger();
        private final AtomicReference<ReadPause> readPause = new AtomicReference<>();
        private final AtomicReference<ReadPause> activeReadPause = new AtomicReference<>();
        private final AtomicReference<ReadPause> latestReadPause = new AtomicReference<>();

        void armCompareAndAdvanceBarrier(int parties) {
            compareParticipants.set(parties);
            compareBarrier.set(new CyclicBarrier(parties));
        }

        void armSaveBarrier(int parties) {
            saveParticipants.set(parties);
            saveBarrier.set(new CyclicBarrier(parties));
        }

        void rejectNextCompareAndAdvanceCalls(int attempts) {
            rejectedCompareCalls.set(0);
            forcedCompareFailures.set(attempts);
        }

        int rejectedCompareAndAdvanceCalls() {
            return rejectedCompareCalls.get();
        }

        void clearBarriers() {
            compareBarrier.set(null);
            compareParticipants.set(0);
            forcedCompareFailures.set(0);
            rejectedCompareCalls.set(0);
            saveBarrier.set(null);
            saveParticipants.set(0);
            releasePausedRead();
            readPause.set(null);
            activeReadPause.set(null);
            latestReadPause.set(null);
        }

        void pauseNextFindAll() {
            ReadPause pause = new ReadPause();
            latestReadPause.set(pause);
            readPause.set(pause);
        }

        boolean awaitPausedRead() throws InterruptedException {
            ReadPause pause = latestReadPause.get();
            return pause != null && pause.readFinished.await(5, TimeUnit.SECONDS);
        }

        void releasePausedRead() {
            ReadPause pause = activeReadPause.getAndSet(null);
            if (pause == null) pause = readPause.getAndSet(null);
            if (pause != null) pause.release.countDown();
        }

        void afterFindAll() {
            ReadPause pause = readPause.getAndSet(null);
            if (pause == null) return;
            activeReadPause.set(pause);
            pause.readFinished.countDown();
            try {
                if (!pause.release.await(5, TimeUnit.SECONDS))
                    throw new IllegalStateException("Timed out waiting to resume a category snapshot.");
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while pausing a category snapshot.", exception);
            }
        }

        void beforeSave() {
            await(saveBarrier, saveParticipants);
        }

        boolean beforeCompareAndAdvance() {
            int failures = forcedCompareFailures.getAndUpdate(value -> Math.max(0, value - 1));
            if (failures > 0) {
                rejectedCompareCalls.incrementAndGet();
                return true;
            }
            await(compareBarrier, compareParticipants);
            return false;
        }

        private static void await(AtomicReference<CyclicBarrier> reference, AtomicInteger participants) {
            CyclicBarrier current = reference.get();
            if (current == null) return;
            if (participants.decrementAndGet() <= 0) reference.compareAndSet(current, null);
            try {
                current.await(5, TimeUnit.SECONDS);
            } catch (Exception exception) {
                throw new IllegalStateException("Timed out waiting for concurrent category commands.", exception);
            }
        }

        private static final class ReadPause {
            private final CountDownLatch readFinished = new CountDownLatch(1);
            private final CountDownLatch release = new CountDownLatch(1);
        }
    }
}
