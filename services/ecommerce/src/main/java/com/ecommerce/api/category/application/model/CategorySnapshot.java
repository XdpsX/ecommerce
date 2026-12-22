package com.ecommerce.api.category.application.model;

import java.util.List;

public record CategorySnapshot(long structureRevision, List<CategoryTreeNode> categories, int maxDepth) {}
