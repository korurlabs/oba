package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for the asset command service.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceAssetServiceLogConstant {

    private ComplianceAssetServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String ASSET_CREATED = "Asset created: id={}, organizationId={}, key={}, status={}";

    public static final String ASSET_UPDATED = "Asset updated: id={}, organizationId={}, status={}";

    public static final String ASSET_DELETED = "Asset deleted: id={}, organizationId={}";
    public static final String ASSET_PARTS_RESET = "Parts of a deleted asset set back to NEW: id={}, "
            + "organizationId={}, parts={}";
}
