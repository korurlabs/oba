package com.korur.oba.connect.nvd.constant.service;

/**
 * Log messages of the NVD CVE services.
 */
public final class NvdCveServiceLogConstant {

    private NvdCveServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String STORING_CVES = "Storing {} NVD CVEs of product {}";
    public static final String CVES_STORED = "Stored NVD CVEs of product {}: stored={}, skipped={}, versions={}";
    public static final String MARKING_PRODUCT = "Marking product {} imported through {}";
    public static final String PRODUCT_MARKED = "Marked product {} imported through {}";
}
