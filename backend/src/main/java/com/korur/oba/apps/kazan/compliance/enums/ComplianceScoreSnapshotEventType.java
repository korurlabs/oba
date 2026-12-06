package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Kind of control change that caused a compliance score snapshot.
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
