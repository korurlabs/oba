package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages the asset validators write before they refuse a lookup, a link, a retirement, a delete or
 * a discovery review of an asset.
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

    // Logged when some linked assets are finds outside the inventory: NEW, LINKED or IGNORED.
    public static final String ASSETS_NOT_KEYED = "Assets outside the inventory: assetIds={}, organizationId={}";

    // Logged when the retirement reason does not match the status.
    public static final String ASSET_RETIREMENT_INCONSISTENT = "Asset retirement inconsistent: status={}, "
            + "reasonGiven={}";

    // Logged when an asset delete is refused because risks still link to it.
    public static final String ASSET_HAS_RISKS = "Asset delete refused, risks link to it: assetId={}, "
            + "organizationId={}, riskKeys={}";

    // Logged when the delete of a discovered asset is refused, since the next sync would bring it back.
    public static final String ASSET_DISCOVERED = "Asset delete refused, it was discovered: assetId={}, "
            + "organizationId={}, source={}";

    // Logged when a review names IDs that are no discovered asset of the organization.
    public static final String REVIEW_ASSETS_NOT_DISCOVERED = "Review refused, not discovered assets of the "
            + "organization: assetIds={}, organizationId={}";

    // Logged when an IN_SCOPE review leaves an asset without an owner or a C/I/A value.
    public static final String REVIEW_INCOMPLETE = "Review refused, in scope without owner or C/I/A: "
            + "assetId={}, organizationId={}";

    // Logged when a LINKED review names no parent, or one that is not keyed, not active, or under review itself.
    public static final String REVIEW_PARENT_INVALID = "Review refused, parent cannot take parts: parentId={}, "
            + "organizationId={}";

    // Logged when an IGNORED review carries no reason.
    public static final String REVIEW_NOTE_MISSING = "Review refused, ignored without a reason: assetIds={}, "
            + "organizationId={}";

    // Logged when risks still link to assets a review would take out of the inventory.
    public static final String REVIEW_ASSETS_HAVE_RISKS = "Review refused, risks link to the assets: assetIds={}, "
            + "organizationId={}, target={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    public static final String VERSION_OUTDATED = "Refused a change of asset {} in organization {}: version {} "
            + "sent, {} stored";

    // Logged when an asset delete is refused because live backup sources are read through the asset.
    public static final String ASSET_HAS_BACKUP_SOURCES = "Asset delete refused, backup sources read it: assetId={}, "
            + "organizationId={}, sources={}";

    // Logged when the owner a write names is no active member of the organization.
    public static final String OWNER_NOT_MEMBER = "Asset owner not a member: ownerId={}, organizationId={}";

    // Logged when the supplier a write names is no supplier relation of the organization in Otak.
    public static final String SUPPLIER_NOT_SUPPLIER = "Asset supplier not a supplier: supplierId={}, organizationId={}";
}
