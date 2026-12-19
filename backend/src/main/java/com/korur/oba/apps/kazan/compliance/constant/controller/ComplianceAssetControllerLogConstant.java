package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceAssetController} writes when
 * an asset request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the asset endpoints free of inline string literals, and gives every
 * endpoint a matching request and completion line so a request can be traced from
 * start to end. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceAssetControllerLogConstant {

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
    private ComplianceAssetControllerLogConstant() {
    }

    // Logged when an asset list request arrives.
    public static final String ASSET_LIST_REQUEST = "Received request to list assets";

    // Logged when an asset list request completes.
    public static final String ASSET_LIST_COMPLETED = "List assets request completed";

    // Logged when a request to read one asset arrives.
    public static final String ASSET_GET_REQUEST = "Received request to get asset";

    // Logged when a request to read one asset completes.
    public static final String ASSET_GET_COMPLETED = "Get asset request completed";

    // Logged when an asset create request arrives.
    public static final String ASSET_CREATE_REQUEST = "Received request to create asset";

    // Logged when an asset create request completes.
    public static final String ASSET_CREATE_COMPLETED = "Create asset request completed";

    // Logged when an asset update request arrives.
    public static final String ASSET_UPDATE_REQUEST = "Received request to update asset";

    // Logged when an asset update request completes.
    public static final String ASSET_UPDATE_COMPLETED = "Update asset request completed";

    // Logged when an asset delete request arrives.
    public static final String ASSET_DELETE_REQUEST = "Received request to delete asset";

    // Logged when an asset delete request completes.
    public static final String ASSET_DELETE_COMPLETED = "Delete asset request completed";

    // Logged when a request to list the suppliers an asset may name arrives.
    public static final String SUPPLIER_CANDIDATES_REQUEST = "Received request to list asset supplier candidates";

    // Logged when a request to list the suppliers an asset may name completes.
    public static final String SUPPLIER_CANDIDATES_COMPLETED = "List asset supplier candidates request completed";
}
