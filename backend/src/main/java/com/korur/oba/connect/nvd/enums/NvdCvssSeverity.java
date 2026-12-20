package com.korur.oba.connect.nvd.enums;

/**
 * Purpose:
 * The CVSS severity NVD gives a CVE with its base score.
 *
 * Bigger picture:
 * CVSS 3.0, 3.1 and 4.0 share these five labels, so a CVE scored in any of them keeps NVD's label
 * as it is. Backed by the PostgreSQL enum shrine_nvd_cvss_severity_enum; a new constant needs a
 * migration that adds the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum NvdCvssSeverity {

    NONE,
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}
