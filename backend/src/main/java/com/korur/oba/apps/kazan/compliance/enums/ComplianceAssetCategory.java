package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names the category of an asset, as the asset inventory method names them. Each
 * value is the inventory's category text in upper snake case ("Third-party service"
 * is {@link #THIRD_PARTY_SERVICE}).
 *
 * Bigger picture:
 * Groups the asset register the way the inventory method does, so the register and
 * the documented method use the same categories. Stored as a PostgreSQL enum and
 * offered as a filter of the asset list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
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
