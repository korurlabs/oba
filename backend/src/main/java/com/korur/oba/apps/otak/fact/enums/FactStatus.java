package com.korur.oba.apps.otak.fact.enums;

/**
 * Purpose:
 * States where a version of a fact stands. Mapped by name to the PostgreSQL enum otak_fact_status_enum, in its order.
 *
 * Bigger picture:
 * That a version has ended is no status: it follows from its end date, so an ended version keeps the status it had.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public enum FactStatus {

    // Waiting for a decision, so it has no approved and no retired moment. A fact has at most one proposed version.
    PROPOSED,

    // Accepted at its required approved moment, not retired. At most one per fact, so it never has two valid texts.
    APPROVED,

    // Out of use since its required retired moment, kept to stay readable. Approved moment only if ever approved.
    RETIRED
}
