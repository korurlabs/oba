package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names the kind of control change that caused a compliance score snapshot.
 *
 * Bigger picture:
 * Stored on each snapshot of the score history, so a jump in the trend can be
 * traced to the kind of change that made it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public enum ComplianceScoreSnapshotEventType {

    // A control was created.
    CONTROL_CREATED,

    // The weight or category of a control changed, with or without its outcome.
    CONTROL_UPDATED,

    // Only the outcome of a control changed.
    CONTROL_OUTCOME_CHANGED,

    // A control was deleted.
    CONTROL_DELETED
}
