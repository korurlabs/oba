package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Rates one aspect of an asset's classification (confidentiality, integrity or
 * availability), and the criticality derived from the three.
 *
 * Bigger picture:
 * Declared from low to high, so the declaration order is the order of the levels and
 * the criticality calculator can take the median of the three ratings by ordinal.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public enum ComplianceAssetLevel {

    // Inconvenient, without consequences for customers or legal compliance.
    LOW,

    // Noticeable damage the organization can repair to a limited extent on its own.
    MEDIUM,

    // Direct damage to customers, their secrets or legal compliance.
    HIGH
}
