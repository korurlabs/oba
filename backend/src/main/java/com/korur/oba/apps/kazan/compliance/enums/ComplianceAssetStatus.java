package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Status of an asset in the inventory.
 */
public enum ComplianceAssetStatus {

    // In use and within the scope of the inventory.
    ACTIVE,

    // No longer in use; kept with the reason, and its number is never reused.
    RETIRED
}
