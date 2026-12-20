package com.korur.oba.connect.nvd.constant;

/**
 * Sources, limits and formats of the import of CVEs from NIST's National Vulnerability Database.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class NvdConstant {

    private NvdConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Import ──────────────────────────────────────────────────────────────
    public static final String IMPORT_LOCK_KEY = "nvd-cve-import";
}
