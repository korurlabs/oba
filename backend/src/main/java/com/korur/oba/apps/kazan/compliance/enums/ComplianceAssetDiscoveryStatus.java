package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Tells where a discovered asset stands in its review.
 *
 * Bigger picture:
 * A sync adds every find as NEW; a reviewer moves it into the inventory, links it to the asset it
 * is part of or ignores it. A hand-made asset has no discovery status.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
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
