package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages the asset validator writes before it refuses a lookup, a retirement or a delete of an
 * asset.
 *
 * Bigger picture:
 * Each refusal is logged with the IDs it concerns, so a 404, 409 or 422 on the asset inventory can be traced to
 * the request. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceAssetExceptionLogConstant {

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
    private ComplianceAssetExceptionLogConstant() {
    }

    // Logged when the organization has no asset with the requested ID.
    public static final String ASSET_NOT_FOUND = "Asset not found: assetId={}, organizationId={}";

    // Logged when some linked asset IDs are no asset of the organization.
    public static final String ASSETS_NOT_FOUND = "Assets not found: assetIds={}, organizationId={}";

    // Logged when the retirement reason does not match the status.
    public static final String ASSET_RETIREMENT_INCONSISTENT = "Asset retirement inconsistent: status={}, "
            + "reasonGiven={}";

    // Logged when an asset delete is refused because risks still link to it.
    public static final String ASSET_HAS_RISKS = "Asset delete refused, risks link to it: assetId={}, "
            + "organizationId={}, riskKeys={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    public static final String VERSION_OUTDATED = "Refused a change of asset {} in organization {}: version {} "
            + "sent, {} stored";
}
