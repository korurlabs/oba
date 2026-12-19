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
 * @updated 2026-12-07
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

    // Logged after the parts of a deleted asset are sent back to review.
    public static final String ASSET_PARTS_RESET = "Parts of a deleted asset set back to NEW: id={}, "
            + "organizationId={}, parts={}";

    // Logged when a page of the asset inventory is asked for.
    public static final String ASSETS_LISTING = "Listing assets: organizationId={}, page={}, amount={}";

    // Logged after a page of the asset inventory is read, with its size and the total that matched.
    public static final String ASSETS_LISTED = "Assets listed: organizationId={}, count={}, total={}";

    // Logged when a bulk write asks for list rows of several assets.
    public static final String ASSET_ROWS_BUILDING = "Building asset rows: organizationId={}, assets={}";

    // Logged after the list rows of several assets are put together.
    public static final String ASSET_ROWS_BUILT = "Asset rows built: organizationId={}, count={}";

    // Logged when an admin starts to create an asset.
    public static final String ASSET_CREATING = "Creating asset: userId={}, organizationId={}";

    // Logged when an admin starts to edit an asset.
    public static final String ASSET_UPDATING = "Updating asset: id={}, userId={}, organizationId={}";

    // Logged when an admin starts to delete an asset.
    public static final String ASSET_DELETING = "Deleting asset: id={}, userId={}, organizationId={}";

    // Logged when an admin starts to review discovered assets, with how many and the status they move to.
    public static final String ASSETS_REVIEWING = "Reviewing discovered assets: userId={}, organizationId={}, "
            + "assets={}, status={}";

    // Logged when one asset is asked for.
    public static final String ASSET_READING = "Reading asset: id={}, organizationId={}";

    // Logged after one asset is read.
    public static final String ASSET_READ = "Asset read: id={}, organizationId={}";

    // Logged when the detail of an asset is put together.
    public static final String ASSET_DETAIL_BUILDING = "Building asset detail: id={}, organizationId={}";

    // Logged after the detail of an asset is put together, with the number of its risks and controls.
    public static final String ASSET_DETAIL_BUILT = "Asset detail built: id={}, organizationId={}, risks={}, controls={}";

    // Logged when another domain asks for the summaries of linked assets.
    public static final String ASSET_SUMMARIES_READING = "Reading asset summaries: organizationId={}, requested={}";

    // Logged after the summaries of linked assets are read, with how many of the requested assets exist.
    public static final String ASSET_SUMMARIES_READ = "Asset summaries read: organizationId={}, found={}";

    // Logged when another domain asks which assets it may link.
    public static final String LINKABLE_ASSETS_FINDING = "Finding linkable assets: organizationId={}, requested={}";

    // Logged after the linkable assets are found, with how many of the requested assets may be linked.
    public static final String LINKABLE_ASSETS_FOUND = "Linkable assets found: organizationId={}, linkable={}";
    // Logged when another domain asks for several assets by ID, external id or resource name.
    public static final String ASSETS_FOR_LINKS_READING = "Reading assets for links: organizationId={}, asked={}";

    // Logged when another domain searches the assets by provider resource name; the text is not logged.
    public static final String ASSETS_BY_RESOURCE_NAME_SEARCHING = "Searching assets by resource name: "
            + "organizationId={}";

    // Logged after the assets another domain asked for are read.
    public static final String ASSETS_FOR_LINKS_READ = "Assets for links read: organizationId={}, found={}";

    // Logged when the suppliers an asset may name are listed for an organization.
    public static final String SUPPLIER_CANDIDATES_LISTING = "Listing asset supplier candidates: organizationId={}";

    // Logged after the suppliers an asset may name are listed.
    public static final String SUPPLIER_CANDIDATES_LISTED = "Asset supplier candidates listed: organizationId={}, "
            + "count={}";
}
