package com.ecommerce.api.category.application.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.category.adapter.http.CategoryMediaClient;
import com.ecommerce.api.category.adapter.persistence.CategoryJpaRepository;
import com.ecommerce.api.category.adapter.persistence.CategoryQueryRepository;
import com.ecommerce.api.category.application.exception.CategoryError;
import com.ecommerce.api.category.application.model.CategoryCreateRequest;
import com.ecommerce.api.category.application.model.CategoryData;
import com.ecommerce.api.category.application.model.CategoryDeleteRequest;
import com.ecommerce.api.category.application.model.CategoryLimits;
import com.ecommerce.api.category.application.model.CategoryListQuery;
import com.ecommerce.api.category.application.model.CategoryLookupItem;
import com.ecommerce.api.category.application.model.CategoryLookupQuery;
import com.ecommerce.api.category.application.model.CategoryMoveRequest;
import com.ecommerce.api.category.application.model.CategoryNameQuery;
import com.ecommerce.api.category.application.model.CategoryParentCandidate;
import com.ecommerce.api.category.application.model.CategoryParentCandidateQuery;
import com.ecommerce.api.category.application.model.CategoryReorderRequest;
import com.ecommerce.api.category.application.model.CategorySnapshot;
import com.ecommerce.api.category.application.model.CategoryStructureBatchRequest;
import com.ecommerce.api.category.application.model.CategoryStructureResult;
import com.ecommerce.api.category.application.model.CategoryTreeNode;
import com.ecommerce.api.category.application.model.CategoryUpdateRequest;
import com.ecommerce.api.category.application.model.CategoryView;
import com.ecommerce.api.category.domain.service.CategorySlugPolicy;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shared.model.PublicMediaImage;
import com.ecommerce.api.shop.application.service.ShopService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CategoryService {
    private final CategoryJpaRepository categories;
    private final CategoryQueryRepository queries;
    private final CategoryLimits limits;
    private final PlatformTransactionManager transactionManager;
    private final CategoryMediaClient mediaClient;
    private final ShopService shops;

    public CategoryView create(CategoryCreateRequest input, UUID actor) {
        return create(input, actor, null);
    }

    public CategoryView create(CategoryCreateRequest input, UUID actor, String bearerToken) {
        String requestedSlug = input.slug() == null ? CategorySlugPolicy.suggest(input.name()) : input.slug();
        if (!CategorySlugPolicy.valid(requestedSlug)) throw invalid("slug");
        UUID id = UUID.randomUUID();
        PublicMediaImage image = input.imageAssetId() == null
                ? null
                : mediaClient.requirePlatformReadyImage(input.imageAssetId(), bearerToken);
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                TransactionTemplate transaction = new TransactionTemplate(transactionManager);
                transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                return transaction.execute(status -> createAttempt(input, actor, id, image));
            } catch (BusinessException exception) {
                if (exception.error() != CategoryError.CATEGORY_STRUCTURE_CONFLICT || attempt == 2) throw exception;
            }
        }
        throw structureConflict();
    }

    private CategoryView createAttempt(CategoryCreateRequest input, UUID actor, UUID id, PublicMediaImage image) {
        queries.setLocalWriteTimeouts();
        queries.lockStructureState();
        String name = input.name();
        String slug = input.slug() == null ? CategorySlugPolicy.suggest(name) : input.slug();
        if (!CategorySlugPolicy.valid(slug)) throw invalid("slug");
        long revision = queries.currentStructureRevision();
        List<CategoryData> tree = categories.findAllData();
        validateConfiguredDepth(tree);
        int parentDepth = input.parentId() == null ? 0 : depthOf(tree, require(tree, input.parentId()));
        ensureDepth(parentDepth + 1);
        UUID parent = input.parentId();
        int order = siblings(tree, parent).size();
        if (!queries.compareAndAdvanceStructureRevision(revision)) throw structureConflict();
        Instant now = now();
        CategoryData saved = categories.saveCategoryAndFlush(CategoryData.create(
                        id,
                        parent,
                        name,
                        slug,
                        input.description(),
                        input.imageAssetId(),
                        input.status().name(),
                        input.visibility().name(),
                        order,
                        now,
                        actor)
                .withImage(image));
        return CategoryView.from(
                saved, revision + 1, effectiveVisibility(saved.id()), breadcrumb(saved, categories.findAllData()));
    }

    @Transactional(readOnly = true)
    public Page<CategoryView> list(CategoryListQuery query) {
        if ((query.rootId() != null && (query.parentId() != null || query.rootsOnly()))
                || (query.parentId() != null && query.rootsOnly())) throw invalid("rootId/parentId");
        long revision = queries.currentStructureRevision();
        verifyConfiguredDepth();
        Page<CategoryData> result = queries.findPage(query);
        List<CategoryData> hierarchy = categories.findAllData();
        Map<UUID, Boolean> effectiveVisibility = queries.effectiveVisibilityFor(
                result.getContent().stream().map(CategoryData::id).toList());
        List<CategoryView> content = result.getContent().stream()
                .map(c -> CategoryView.from(
                        c, revision, effectiveVisibility.getOrDefault(c.id(), false), breadcrumb(c, hierarchy)))
                .toList();
        return new PageImpl<>(content, result.getPageable(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public CategoryView get(UUID id) {
        CategoryData category = find(id);
        return CategoryView.from(
                category,
                queries.currentStructureRevision(),
                effectiveVisibility(category.id()),
                breadcrumb(category, categories.findAllData()));
    }

    @Transactional(readOnly = true)
    public Page<CategoryLookupItem> lookup(UUID shopId, UUID actorId, CategoryLookupQuery query) {
        shops.ownedDetail(shopId, actorId);
        return queries.findAssignablePage(query, limits.maxDepth());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireAssignable(UUID categoryId) {
        queries.setLocalWriteTimeouts();
        queries.lockStructureState();
        if (!queries.isAssignable(categoryId, limits.maxDepth())) {
            throw new BusinessException(CategoryError.CATEGORY_NOT_ASSIGNABLE);
        }
    }

    @Transactional(readOnly = true)
    public boolean isAssignable(UUID categoryId) {
        return queries.isAssignable(categoryId, limits.maxDepth());
    }

    @Transactional(readOnly = true)
    public String suggest(CategoryNameQuery query) {
        return CategorySlugPolicy.suggest(query.name());
    }

    @Transactional(readOnly = true)
    public Page<CategoryParentCandidate> parentCandidates(CategoryParentCandidateQuery query) {
        List<CategoryData> all = categories.findAllData();
        validateConfiguredDepth(all);
        Set<UUID> excluded = query.excludeCategoryId() == null ? Set.of() : descendants(all, query.excludeCategoryId());
        int subtreeHeight = query.excludeCategoryId() == null ? 1 : subtreeHeight(all, query.excludeCategoryId());
        String term = query.q() == null ? "" : query.q().toLowerCase(Locale.ROOT);
        List<CategoryParentCandidate> eligible = all.stream()
                .filter(category -> !excluded.contains(category.id()))
                .filter(category -> depthOf(all, category) + subtreeHeight <= limits.maxDepth())
                .map(category -> new CategoryParentCandidate(
                        category.id(),
                        category.name(),
                        breadcrumb(category, all),
                        depthOf(all, category),
                        category.version()))
                .filter(candidate -> term.isEmpty()
                        || String.join(" / ", candidate.breadcrumb())
                                .toLowerCase(Locale.ROOT)
                                .contains(term))
                .sorted(Comparator.comparing(
                                (CategoryParentCandidate candidate) -> String.join(" / ", candidate.breadcrumb()),
                                String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(CategoryParentCandidate::id))
                .toList();
        int from = (int) Math.min((long) query.page() * query.size(), eligible.size());
        int to = Math.min(from + query.size(), eligible.size());
        return new PageImpl<>(eligible.subList(from, to), PageRequest.of(query.page(), query.size()), eligible.size());
    }

    public CategoryView update(UUID id, CategoryUpdateRequest input, UUID actor, String bearerToken) {
        CategoryData current = find(id);
        checkVersion(current, input.expectedVersion());
        String name = input.name();
        String slug = input.slug();
        UUID imageId = switch (input.imageAction()) {
            case KEEP -> {
                if (input.imageAssetId() != null) throw invalid("imageAssetId");
                yield current.imageAssetId();
            }
            case SET -> {
                if (input.imageAssetId() == null) throw invalid("imageAssetId");
                yield input.imageAssetId();
            }
            case REMOVE -> {
                if (input.imageAssetId() != null) throw invalid("imageAssetId");
                yield null;
            }
        };
        PublicMediaImage image =
                input.imageAction() == com.ecommerce.api.category.application.model.CategoryImageAction.SET
                                && !Objects.equals(imageId, current.imageAssetId())
                        ? mediaClient.requirePlatformReadyImage(imageId, bearerToken)
                        : null;
        String imageUrl = image != null ? image.url() : current.imageUrl();
        String thumbnailUrl = image != null ? image.thumbnailUrl() : current.imageThumbnailUrl();
        String previewUrl = image != null ? image.previewUrl() : current.imagePreviewUrl();
        if (input.imageAction() == com.ecommerce.api.category.application.model.CategoryImageAction.REMOVE) {
            imageUrl = null;
            thumbnailUrl = null;
            previewUrl = null;
        }
        final String canonicalUrl = imageUrl;
        final String canonicalThumbnail = thumbnailUrl;
        final String canonicalPreview = previewUrl;
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            queries.setLocalWriteTimeouts();
            queries.lockStructureState();
            CategoryData latest = find(id);
            checkVersion(latest, input.expectedVersion());
            CategoryData changed = latest.update(
                    name,
                    slug,
                    input.description(),
                    imageId,
                    canonicalUrl,
                    canonicalThumbnail,
                    canonicalPreview,
                    input.status().name(),
                    input.visibility().name(),
                    now(),
                    actor);
            changed = categories.saveCategoryAndFlush(changed);
            return CategoryView.from(
                    changed,
                    queries.currentStructureRevision(),
                    effectiveVisibility(changed.id()),
                    breadcrumb(changed, categories.findAllData()));
        });
    }

    public CategoryView update(UUID id, CategoryUpdateRequest input, UUID actor) {
        return update(id, input, actor, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CategorySnapshot snapshot() {
        List<CategoryData> all = categories.findAllData().stream()
                .sorted(Comparator.comparing(CategoryData::parentId, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparingInt(CategoryData::displayOrder))
                .toList();
        validateConfiguredDepth(all);
        long revision = queries.currentStructureRevision();
        List<CategoryTreeNode> nodes = new ArrayList<>();
        appendTree(all, null, nodes, revision);
        return new CategorySnapshot(revision, nodes, limits.maxDepth());
    }

    @Transactional
    public CategoryStructureResult move(UUID id, CategoryMoveRequest input, UUID actor) {
        queries.setLocalWriteTimeouts();
        queries.lockStructureState();
        long revision = queries.currentStructureRevision();
        checkRevision(input.expectedStructureRevision(), revision);
        List<CategoryData> tree = categories.findAllData();
        validateConfiguredDepth(tree);
        CategoryData target = require(tree, id);
        checkVersion(target, input.expectedVersion());
        if (Objects.equals(target.parentId(), input.parentId()))
            return new CategoryStructureResult(
                    revision,
                    CategoryView.from(
                            target,
                            revision,
                            effectiveVisibility(target.id()),
                            breadcrumb(target, categories.findAllData())));
        CategoryData parent = input.parentId() == null ? null : require(tree, input.parentId());
        Set<UUID> descendants = descendants(tree, id);
        if (Objects.equals(id, input.parentId()) || descendants.contains(input.parentId()))
            throw new BusinessException(
                    CategoryError.INVALID_CATEGORY_HIERARCHY, "The requested parent creates a cycle.");
        int newParentDepth = parent == null ? 0 : depthOf(tree, parent);
        int subtreeHeight = subtreeHeight(tree, id);
        ensureDepth(newParentDepth + subtreeHeight);
        if (!queries.compareAndAdvanceStructureRevision(revision)) throw structureConflict();
        List<CategoryData> source = siblings(tree, target.parentId());
        List<CategoryData> destination = siblings(tree, input.parentId());
        source.remove(target);
        Instant now = now();
        for (int index = 0; index < source.size(); index++) {
            CategoryData category = source.get(index);
            if (category.displayOrder() != index) {
                categories.saveCategoryAndFlush(compact(category, index, actor, now));
            }
        }
        int next = destination.size();
        target = categories.saveCategoryAndFlush(target.move(input.parentId(), next, now, actor));
        categories.flushCategories();
        return new CategoryStructureResult(
                revision + 1,
                CategoryView.from(
                        target,
                        revision + 1,
                        effectiveVisibility(target.id()),
                        breadcrumb(target, categories.findAllData())));
    }

    @Transactional
    public CategoryStructureResult reorder(CategoryReorderRequest input, UUID actor) {
        queries.setLocalWriteTimeouts();
        queries.lockStructureState();
        long revision = queries.currentStructureRevision();
        checkRevision(input.expectedStructureRevision(), revision);
        List<CategoryData> tree = categories.findAllData();
        validateConfiguredDepth(tree);
        if (input.parentId() != null) require(tree, input.parentId());
        List<CategoryData> siblings = siblings(tree, input.parentId());
        List<UUID> currentIds = siblings.stream().map(CategoryData::id).toList();
        if (input.orderedIds() == null
                || input.orderedIds().size() != currentIds.size()
                || new HashSet<>(input.orderedIds()).size()
                        != input.orderedIds().size()
                || !new HashSet<>(currentIds).equals(new HashSet<>(input.orderedIds()))) throw invalid("orderedIds");
        if (currentIds.equals(input.orderedIds())) return new CategoryStructureResult(revision, null);
        if (!queries.compareAndAdvanceStructureRevision(revision)) throw structureConflict();
        Map<UUID, CategoryData> byId = new HashMap<>();
        siblings.forEach(c -> byId.put(c.id(), c));
        Instant now = now();
        for (int index = 0; index < input.orderedIds().size(); index++)
            categories.saveCategoryAndFlush(compact(byId.get(input.orderedIds().get(index)), index, actor, now));
        categories.flushCategories();
        return new CategoryStructureResult(revision + 1, null);
    }

    @Transactional
    public CategorySnapshot saveStructure(CategoryStructureBatchRequest input, UUID actor) {
        queries.setLocalWriteTimeouts();
        queries.lockStructureState();
        long revision = queries.currentStructureRevision();
        checkRevision(input.expectedStructureRevision(), revision);
        List<CategoryData> tree = categories.findAllData();
        validateConfiguredDepth(tree);
        Map<UUID, CategoryData> byId = new HashMap<>();
        Map<UUID, UUID> parents = new HashMap<>();
        Map<UUID, Integer> orders = new HashMap<>();
        tree.forEach(category -> {
            byId.put(category.id(), category);
            parents.put(category.id(), category.parentId());
            orders.put(category.id(), category.displayOrder());
        });

        Set<UUID> checkedVersions = new HashSet<>();
        for (CategoryStructureBatchRequest.CategoryVersion expected : input.expectedVersions()) {
            if (!checkedVersions.add(expected.categoryId())) throw invalid("expectedVersions");
            checkVersion(require(tree, expected.categoryId()), expected.version());
        }

        Set<UUID> moved = new HashSet<>();
        Map<UUID, UUID> finalParents = new HashMap<>();
        for (CategoryStructureBatchRequest.CategoryStructureMove move : input.moves()) {
            if (!moved.add(move.categoryId()) || (move.beforeId() != null && move.afterId() != null))
                throw invalid("moves");
            finalParents.put(move.categoryId(), move.parentId());
        }

        for (CategoryStructureBatchRequest.CategoryStructureMove move : input.moves()) {
            CategoryData category = require(tree, move.categoryId());
            requireEditableInProjection(input.projection(), category.id(), parents, byId);
            if (move.parentId() != null) {
                require(tree, move.parentId());
                if ("EFFECTIVELY_VISIBLE".equals(input.projection()))
                    requireEditableInProjection(input.projection(), move.parentId(), parents, byId);
            }
            Set<UUID> subtree = descendants(parents, category.id());
            if (subtree.contains(move.parentId())) throw invalidHierarchy();

            UUID sourceParent = parents.get(category.id());
            if (Objects.equals(sourceParent, move.parentId())) throw invalid("moves");
            List<UUID> source = orderedSiblings(parents, orders, sourceParent);
            source.remove(category.id());
            reindex(source, orders);
            parents.put(category.id(), move.parentId());
            List<UUID> destination = orderedSiblings(parents, orders, move.parentId());
            destination.remove(category.id());
            destination.removeIf(siblingId ->
                    moved.contains(siblingId) && !Objects.equals(finalParents.get(siblingId), move.parentId()));
            int insertAt = anchorIndex(destination, move.beforeId(), move.afterId(), input.projection(), parents, byId);
            destination.add(insertAt, category.id());
            reindex(destination, orders);
        }

        Set<UUID> orderedParents = new HashSet<>();
        for (CategoryStructureBatchRequest.CategoryStructureOrder order : input.orders()) {
            if (!orderedParents.add(order.parentId())) throw invalid("orders");
            if (order.parentId() != null) require(tree, order.parentId());
            List<UUID> allSiblings = orderedSiblings(parents, orders, order.parentId());
            List<UUID> projected = "ALL".equals(input.projection())
                    ? allSiblings
                    : allSiblings.stream()
                            .filter(id -> isEffectivelyVisible(id, parents, byId))
                            .toList();
            List<UUID> requested = order.orderedIds();
            if (new HashSet<>(requested).size() != requested.size()) throw invalid("orderedIds");
            if (requested.size() != projected.size() || !new HashSet<>(requested).equals(new HashSet<>(projected))) {
                if ("EFFECTIVELY_VISIBLE".equals(input.projection())) throw structureConflict();
                throw invalid("orderedIds");
            }
            if ("ALL".equals(input.projection())) {
                reindex(requested, orders);
            } else {
                int projectedIndex = 0;
                for (int index = 0; index < allSiblings.size(); index++) {
                    UUID sibling = allSiblings.get(index);
                    if (isEffectivelyVisible(sibling, parents, byId)) {
                        allSiblings.set(index, requested.get(projectedIndex++));
                    }
                }
                reindex(allSiblings, orders);
            }
        }

        Set<UUID> requiredVersions = new HashSet<>();
        for (CategoryStructureBatchRequest.CategoryStructureMove move : input.moves()) {
            requiredVersions.add(move.categoryId());
            if (move.parentId() != null) requiredVersions.add(move.parentId());
            if (move.beforeId() != null) requiredVersions.add(move.beforeId());
            if (move.afterId() != null) requiredVersions.add(move.afterId());
        }
        input.orders().forEach(order -> requiredVersions.addAll(order.orderedIds()));
        if (!checkedVersions.containsAll(requiredVersions)) throw invalid("expectedVersions");

        validateFinalHierarchy(parents);
        boolean changed = tree.stream()
                .anyMatch(category -> !Objects.equals(category.parentId(), parents.get(category.id()))
                        || category.displayOrder() != orders.get(category.id()));
        if (!changed) return snapshot();
        if (!queries.compareAndAdvanceStructureRevision(revision)) throw structureConflict();
        Instant now = now();
        for (CategoryData category : tree) {
            UUID parentId = parents.get(category.id());
            int displayOrder = orders.get(category.id());
            if (!Objects.equals(category.parentId(), parentId) || category.displayOrder() != displayOrder) {
                categories.saveCategoryAndFlush(category.move(parentId, displayOrder, now, actor));
            }
        }
        categories.flushCategories();
        return snapshot();
    }

    @Transactional
    public void delete(UUID id, CategoryDeleteRequest input, UUID actor) {
        queries.setLocalWriteTimeouts();
        queries.lockStructureState();
        long revision = queries.currentStructureRevision();
        checkRevision(input.expectedStructureRevision(), revision);
        List<CategoryData> tree = categories.findAllData();
        validateConfiguredDepth(tree);
        CategoryData target = require(tree, id);
        checkVersion(target, input.expectedVersion());
        if (tree.stream().anyMatch(c -> Objects.equals(c.parentId(), id)))
            throw new BusinessException(CategoryError.CATEGORY_IN_USE, "Category has child categories.");
        if (queries.isReferencedByProduct(id))
            throw new BusinessException(CategoryError.CATEGORY_IN_USE, "Category is assigned to a Product.");
        if (!queries.compareAndAdvanceStructureRevision(revision)) throw structureConflict();
        categories.deleteCategory(target);
        Instant now = now();
        for (CategoryData sibling : siblings(tree, target.parentId()))
            if (sibling.displayOrder() > target.displayOrder())
                categories.saveCategoryAndFlush(compact(sibling, sibling.displayOrder() - 1, actor, now));
        categories.flushCategories();
    }

    private CategoryData compact(CategoryData entity, int order, UUID actor, Instant now) {
        return entity.move(entity.parentId(), order, now, actor);
    }

    private Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    private CategoryData find(UUID id) {
        return categories.findDataById(id).orElseThrow(() -> notFound());
    }

    private CategoryData require(List<CategoryData> all, UUID id) {
        return all.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow(() -> notFound());
    }

    private Set<UUID> descendants(List<CategoryData> all, UUID root) {
        Set<UUID> ids = new HashSet<>();
        ids.add(root);
        boolean changed;
        do {
            changed = false;
            for (CategoryData c : all) if (ids.contains(c.parentId())) changed |= ids.add(c.id());
        } while (changed);
        return ids;
    }

    private Set<UUID> descendants(Map<UUID, UUID> parents, UUID root) {
        Set<UUID> ids = new HashSet<>();
        ids.add(root);
        boolean changed;
        do {
            changed = false;
            for (Map.Entry<UUID, UUID> entry : parents.entrySet())
                if (ids.contains(entry.getValue())) changed |= ids.add(entry.getKey());
        } while (changed);
        return ids;
    }

    private List<UUID> orderedSiblings(Map<UUID, UUID> parents, Map<UUID, Integer> orders, UUID parentId) {
        return parents.entrySet().stream()
                .filter(entry -> Objects.equals(entry.getValue(), parentId))
                .map(Map.Entry::getKey)
                .sorted(Comparator.comparingInt(orders::get))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private void reindex(List<UUID> siblings, Map<UUID, Integer> orders) {
        for (int index = 0; index < siblings.size(); index++) orders.put(siblings.get(index), index);
    }

    private int anchorIndex(
            List<UUID> destination,
            UUID beforeId,
            UUID afterId,
            String projection,
            Map<UUID, UUID> parents,
            Map<UUID, CategoryData> byId) {
        UUID anchor = beforeId == null ? afterId : beforeId;
        if (anchor == null) {
            if ("EFFECTIVELY_VISIBLE".equals(projection)
                    && destination.stream().anyMatch(id -> isEffectivelyVisible(id, parents, byId)))
                throw invalid("anchor");
            return destination.size();
        }
        int index = destination.indexOf(anchor);
        if (index < 0) throw invalid("anchor");
        if ("EFFECTIVELY_VISIBLE".equals(projection)) requireEditableInProjection(projection, anchor, parents, byId);
        return beforeId == null ? index + 1 : index;
    }

    private void requireEditableInProjection(
            String projection, UUID id, Map<UUID, UUID> parents, Map<UUID, CategoryData> byId) {
        if (!"ALL".equals(projection) && !isEffectivelyVisible(id, parents, byId)) throw structureConflict();
    }

    private boolean isEffectivelyVisible(UUID id, Map<UUID, UUID> parents, Map<UUID, CategoryData> byId) {
        Set<UUID> seen = new HashSet<>();
        UUID current = id;
        while (current != null) {
            if (!seen.add(current)) throw new IllegalStateException("Stored category cycle.");
            CategoryData category = byId.get(current);
            if (category == null) return false;
            if (!"ACTIVE".equals(category.status()) || !"PUBLIC".equals(category.visibility())) return false;
            current = parents.get(current);
        }
        return true;
    }

    private void validateFinalHierarchy(Map<UUID, UUID> parents) {
        for (UUID id : parents.keySet()) {
            int depth = 0;
            UUID current = id;
            Set<UUID> seen = new HashSet<>();
            while (current != null) {
                if (!seen.add(current)) throw invalidHierarchy();
                depth++;
                current = parents.get(current);
            }
            ensureDepth(depth);
        }
    }

    private BusinessException invalidHierarchy() {
        return new BusinessException(CategoryError.INVALID_CATEGORY_HIERARCHY, "The requested parent creates a cycle.");
    }

    private int depthOf(List<CategoryData> all, CategoryData c) {
        int depth = 1;
        UUID parent = c.parentId();
        Set<UUID> seen = new HashSet<>();
        seen.add(c.id());
        while (parent != null) {
            if (!seen.add(parent)) throw new IllegalStateException("Stored category cycle.");
            CategoryData p = require(all, parent);
            depth++;
            parent = p.parentId();
        }
        ensureDepth(depth);
        return depth;
    }

    private void validateConfiguredDepth(List<CategoryData> all) {
        for (CategoryData category : all) depthOf(all, category);
    }

    private void verifyConfiguredDepth() {
        if (!queries.hierarchyWithinDepth(limits.maxDepth())) {
            throw new IllegalStateException("Configured maximum depth is below the current category tree depth.");
        }
    }

    private int subtreeHeight(List<CategoryData> all, UUID root) {
        int rootDepth = depthOf(all, require(all, root));
        return descendants(all, root).stream()
                .map(id -> depthOf(all, require(all, id)) - rootDepth + 1)
                .max(Integer::compare)
                .orElse(1);
    }

    private List<CategoryData> siblings(List<CategoryData> all, UUID parent) {
        return new ArrayList<>(all.stream()
                .filter(c -> Objects.equals(c.parentId(), parent))
                .sorted(Comparator.comparingInt(CategoryData::displayOrder))
                .toList());
    }

    private CategoryTreeNode treeNode(CategoryData c, List<CategoryData> all, long revision) {
        int depth = depthOf(all, c);
        boolean effective = c.status().equals("ACTIVE") && c.visibility().equals("PUBLIC");
        CategoryData parent = c.parentId() == null ? null : require(all, c.parentId());
        while (parent != null) {
            effective &= parent.status().equals("ACTIVE") && parent.visibility().equals("PUBLIC");
            parent = parent.parentId() == null ? null : require(all, parent.parentId());
        }
        return new CategoryTreeNode(CategoryView.from(c, revision, effective, breadcrumb(c, all)), depth, effective);
    }

    private void appendTree(List<CategoryData> all, UUID parent, List<CategoryTreeNode> result, long revision) {
        for (CategoryData category : siblings(all, parent)) {
            result.add(treeNode(category, all, revision));
            appendTree(all, category.id(), result, revision);
        }
    }

    private List<String> breadcrumb(CategoryData category, List<CategoryData> all) {
        List<String> result = new ArrayList<>();
        CategoryData current = category;
        while (current != null) {
            result.add(0, current.name());
            UUID parentId = current.parentId();
            current = parentId == null
                    ? null
                    : all.stream()
                            .filter(candidate -> candidate.id().equals(parentId))
                            .findFirst()
                            .orElse(null);
        }
        return List.copyOf(result);
    }

    private boolean effectiveVisibility(UUID id) {
        return queries.effectiveVisibilityFor(List.of(id)).getOrDefault(id, false);
    }

    private void ensureDepth(int depth) {
        if (depth > limits.maxDepth())
            throw new BusinessException(
                    CategoryError.CATEGORY_DEPTH_EXCEEDED, "The category exceeds the configured maximum depth.");
    }

    private void checkVersion(CategoryData entity, long expected) {
        if (entity.version() != null && entity.version() != expected)
            throw new BusinessException(CategoryError.CATEGORY_VERSION_CONFLICT, "The category has changed.");
    }

    private void checkRevision(long expected, long current) {
        if (expected != current) throw structureConflict();
    }

    private BusinessException notFound() {
        return new BusinessException(CategoryError.CATEGORY_NOT_FOUND, "Category was not found.");
    }

    private BusinessException structureConflict() {
        return new BusinessException(
                CategoryError.CATEGORY_STRUCTURE_CONFLICT, "The category structure has changed; refetch it and retry.");
    }

    private BusinessException invalid(String field) {
        return new BusinessException(
                CommonError.BAD_REQUEST, "The supplied category fields are invalid: " + field + ".");
    }
}
