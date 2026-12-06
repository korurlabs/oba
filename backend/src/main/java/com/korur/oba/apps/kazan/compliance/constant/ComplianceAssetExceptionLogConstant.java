package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Log message constants for asset exception paths.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceAssetExceptionLogConstant {

    private ComplianceAssetExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for an asset the organization does not have.
     */
    public static final String ASSET_NOT_FOUND = "Asset not found: assetId={}, organizationId={}";

    /**
     * Log message for asset IDs that are no asset of the organization.
     */
    public static final String ASSETS_NOT_FOUND = "Assets not found: assetIds={}, organizationId={}";

    /**
     * Log message for a retirement reason that does not match the status.
     */
    public static final String ASSET_RETIREMENT_INCONSISTENT = "Asset retirement inconsistent: status={}, "
            + "reasonGiven={}";

    /**
     * Log message for a delete of an asset that risks link to.
     */
    public static final String ASSET_HAS_RISKS = "Asset delete refused, risks link to it: assetId={}, "
            + "organizationId={}, riskKeys={}";
    public static final String ASSET_DISCOVERED = "Asset delete refused, it was discovered: assetId={}, "
            + "organizationId={}, source={}";
}
