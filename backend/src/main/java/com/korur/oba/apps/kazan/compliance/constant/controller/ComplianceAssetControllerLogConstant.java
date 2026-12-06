package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Log message constants for asset controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceAssetControllerLogConstant {

    private ComplianceAssetControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String ASSET_LIST_REQUEST = "Received request to list assets";
    public static final String ASSET_LIST_COMPLETED = "List assets request completed";

    public static final String ASSET_CREATE_REQUEST = "Received request to create asset";
    public static final String ASSET_CREATE_COMPLETED = "Create asset request completed";

    public static final String ASSET_UPDATE_REQUEST = "Received request to update asset";
    public static final String ASSET_UPDATE_COMPLETED = "Update asset request completed";

    public static final String ASSET_DELETE_REQUEST = "Received request to delete asset";
    public static final String ASSET_DELETE_COMPLETED = "Delete asset request completed";
}
