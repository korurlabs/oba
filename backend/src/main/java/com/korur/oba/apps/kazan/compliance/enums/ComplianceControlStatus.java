package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Workflow status of a control.
 *
 * Workflow only: the compliance score calculation never reads it. The scored answer
 * is {@link ComplianceControlOutcome}.
 */
public enum ComplianceControlStatus {

    // Work on the control has not begun.
    NOT_STARTED,

    // Someone is working on the control.
    IN_PROGRESS,

    // Work on the control is finished.
    DONE,

    // The control does not apply to the organization, as far as the workflow goes.
    NOT_APPLICABLE;

    /**
     * The status a control gets with an outcome: {@link ComplianceControlOutcome#TODO}
     * has not been started, {@link ComplianceControlOutcome#NOT_APPLICABLE} stays
     * not applicable, and any answered outcome is done.
     *
     * @param outcome the control's outcome
     * @return the status that outcome implies
     */
    public static ComplianceControlStatus fromOutcome(ComplianceControlOutcome outcome) {
        return switch (outcome) {
            case TODO -> NOT_STARTED;
            case NOT_APPLICABLE -> NOT_APPLICABLE;
            case PASS, PARTIAL, FAIL, NO_LICENSE -> DONE;
        };
    }
}
