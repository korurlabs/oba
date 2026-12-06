package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Where a discovered asset stands in its review. A hand-made asset has none.
 */
public enum ComplianceAssetDiscoveryStatus {

    // Found and not reviewed yet.
    NEW,

    // A real inventory asset, with its own key.
    IN_SCOPE,

    // Part of another asset; it keeps its row and its sync but gets no key.
    LINKED,

    // Outside the ISMS scope, with a reason.
    IGNORED
}
