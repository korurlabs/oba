package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceAssetController} returns in
 * the standard response after an asset request succeeds.
 *
 * Bigger picture:
 * Keeps the asset endpoints free of inline string literals, so every success message
 * of the asset register is defined in one place. Final with a private constructor,
 * since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceAssetControllerResponseConstant {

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
    private ComplianceAssetControllerResponseConstant() {
    }

    // Returned with the asset list.
    public static final String RESPONSE_ASSET_LIST_RETRIEVED = "Assets retrieved successfully";

    // Returned with one asset read by its ID.
    public static final String RESPONSE_ASSET_RETRIEVED = "Asset retrieved successfully";

    // Returned after an asset is created.
    public static final String RESPONSE_ASSET_CREATED = "Asset created successfully";

    // Returned after an asset is updated.
    public static final String RESPONSE_ASSET_UPDATED = "Asset updated successfully";

    // Returned after an asset is deleted.
    public static final String RESPONSE_ASSET_DELETED = "Asset deleted successfully";

    // Returned with the suppliers an asset may name.
    public static final String RESPONSE_SUPPLIER_CANDIDATES_RETRIEVED = "Asset supplier candidates retrieved "
            + "successfully";
}
