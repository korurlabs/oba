package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Category of an asset, as the asset inventory method names them. Each value is the
 * inventory's category text in upper snake case ("Third-party service" is
 * THIRD_PARTY_SERVICE).
 */
public enum ComplianceAssetCategory {

    // Software the organization builds or runs, such as an application or a library.
    SOFTWARE,

    // A service another company provides and the organization uses, such as a SaaS tool.
    THIRD_PARTY_SERVICE,

    // Data and documents, such as customer data, source code or contracts.
    INFORMATION,

    // Platforms and networks the software runs on, such as a cluster or a cloud account.
    INFRASTRUCTURE,

    // An identity with access, such as an administrator or a service account.
    ACCOUNT,

    // A physical device, such as a laptop or a phone.
    HARDWARE,

    // A place or physical item, such as an office or a key.
    PHYSICAL
}
