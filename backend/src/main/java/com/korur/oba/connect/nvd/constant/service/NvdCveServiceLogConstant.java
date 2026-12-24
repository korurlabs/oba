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
    public static final String MARKING_PRODUCT = "Marking product {} imported through {}, complete={}";
    public static final String PRODUCT_MARKED = "Marked product {} imported through {}, complete={}";
    public static final String IMPORTING_CVES = "Importing NVD CVEs of {} products changed up to {}";
    public static final String CVES_IMPORTED = "Imported NVD CVEs: products={}, requests={}, stored={}, failed={}";
    public static final String PRODUCT_SKIPPED = "NVD CVEs of {}:{} skipped this run: {}";
    public static final String PRODUCT_IMPORT_FAILED = "Importing the NVD CVEs of {}:{} failed";
}
