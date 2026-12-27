package com.korur.oba.apps.otak.fact.enums;

/**
 * Where a version of a fact stands. Mapped by name to the PostgreSQL enum
 * otak_fact_status_enum, in its order. That a version has ended is no status: it follows from
 * its end date, so a version that has ended keeps the status it had.
 */
public enum FactStatus {

    /**
     * Waiting for a decision, so it has no approved and no retired moment. A fact has at most
     * one proposed version.
     */
    PROPOSED,

    /**
     * Accepted at its approved moment, which it must have; not retired. A fact has at most one
     * approved version, so that it never has two valid texts at once.
     */
    APPROVED,

    /**
     * No longer in use since its retired moment, which it must have; kept so that earlier texts
     * stay readable. It has an approved moment only if it was ever approved.
     */
    RETIRED
}
