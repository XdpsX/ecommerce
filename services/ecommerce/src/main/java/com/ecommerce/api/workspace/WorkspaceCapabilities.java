package com.ecommerce.api.workspace;

public record WorkspaceCapabilities(
        boolean platform,
        boolean categoryRead,
        boolean categoryWrite,
        boolean brandRead,
        boolean brandWrite,
        boolean variantOptionRead,
        boolean variantOptionWrite,
        boolean shopRegistryRead,
        boolean shopProvision,
        boolean shopRead,
        boolean shopWrite,
        boolean productRead,
        boolean productWrite,
        boolean catalogLookupRead,
        boolean shopMediaRead,
        boolean shopMediaUpload,
        boolean inventoryRead,
        boolean inventoryWrite,
        boolean orderRead,
        boolean orderWrite) {}
