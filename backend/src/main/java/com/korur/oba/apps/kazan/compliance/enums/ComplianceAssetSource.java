package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Tells where a compliance asset comes from.
 *
 * Bigger picture:
 * Every source but MANUAL has a collector, and only its assets are synced and reviewed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public enum ComplianceAssetSource {

    // Made by hand in Kazan.
    MANUAL,

    // Found through the organization's Azure connections.
    AZURE,

    // Found through the GitHub App.
    GITHUB,

    // A Mac that Ulak manages for the organization.
    ULAK
}
