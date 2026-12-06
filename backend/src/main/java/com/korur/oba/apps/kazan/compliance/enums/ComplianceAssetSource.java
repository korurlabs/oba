package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Where a compliance asset comes from.
 */
public enum ComplianceAssetSource {

    // Made by hand in Kazan.
    MANUAL,

    // Found through the organization's Azure connections.
    AZURE,

    // Found through the GitHub App.
    GITHUB
}
