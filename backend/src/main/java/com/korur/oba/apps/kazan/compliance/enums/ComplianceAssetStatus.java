package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Tells whether an asset is in use or retired.
 *
 * Bigger picture:
 * Retiring instead of deleting keeps an asset that risks still point at in the
 * inventory, with the reason it left, so the history an auditor reads stays whole.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public enum ComplianceAssetStatus {

    // In use and within the scope of the inventory.
    ACTIVE,

    // No longer in use; kept with the reason, and its number is never reused.
    RETIRED
}
