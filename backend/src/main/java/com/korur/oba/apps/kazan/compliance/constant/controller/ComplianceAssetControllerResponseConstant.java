package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Response message constants for asset controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceAssetControllerResponseConstant {

    private ComplianceAssetControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_ASSET_LIST_RETRIEVED = "Assets retrieved successfully";
    public static final String RESPONSE_ASSET_CREATED = "Asset created successfully";
    public static final String RESPONSE_ASSET_UPDATED = "Asset updated successfully";
    public static final String RESPONSE_ASSET_DELETED = "Asset deleted successfully";
}
