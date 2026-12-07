package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceAssetServiceImpl}
 * writes after a write to the asset inventory.
 *
 * Bigger picture:
 * Each create, update and delete is logged with the asset and the organization, so changes to the scope of the
 * risk assessment can be traced. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceAssetServiceLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    private ComplianceAssetServiceLogConstant() {
    }

    // Logged after a new asset is saved with its key.
    public static final String ASSET_CREATED = "Asset created: id={}, organizationId={}, key={}, status={}";

    // Logged after an asset is saved with its new fields.
    public static final String ASSET_UPDATED = "Asset updated: id={}, organizationId={}, status={}";

    // Logged after an asset and its control links are removed.
    public static final String ASSET_DELETED = "Asset deleted: id={}, organizationId={}";

    // Logged when a page of the asset inventory is asked for.
    public static final String ASSETS_LISTING = "Listing assets: organizationId={}, page={}, amount={}";

    // Logged after a page of the asset inventory is read, with its size and the total that matched.
    public static final String ASSETS_LISTED = "Assets listed: organizationId={}, count={}, total={}";
}
