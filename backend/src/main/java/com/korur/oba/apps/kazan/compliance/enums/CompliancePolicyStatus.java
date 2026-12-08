package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Records where a policy stands in the register: being written, in force, or withdrawn.
 *
 * Bigger picture:
 * The status decides which writes a policy accepts and which dates it carries. Only an
 * active policy has review dates, since only a policy in force is reviewed; only a
 * retired one has a retirement day and reason, and it is read-only from then on. A draft
 * is deleted instead of retired, because it was never in force.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public enum CompliancePolicyStatus {

    // Being written; not in force and without review dates.
    DRAFT,

    // In force, with the date it was last reviewed and the date its next review is due.
    ACTIVE,

    // Withdrawn with a day and a reason; read-only and kept for the record.
    RETIRED
}
