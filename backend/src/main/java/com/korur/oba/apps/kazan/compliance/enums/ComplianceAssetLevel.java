package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Level of one aspect of an asset's classification (confidentiality, integrity or
 * availability), and of the criticality derived from the three.
 *
 * Declared from low to high, so the declaration order is the order of the levels.
 */
public enum ComplianceAssetLevel {

    // Inconvenient, without consequences for customers or legal compliance.
    LOW,

    // Noticeable damage the organization can repair to a limited extent on its own.
    MEDIUM,

    // Direct damage to customers, their secrets or legal compliance.
    HIGH
}
