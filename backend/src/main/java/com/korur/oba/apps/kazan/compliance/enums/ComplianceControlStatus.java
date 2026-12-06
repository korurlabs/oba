package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names how far the work on a control has come, so a team can plan and track it.
 *
 * Bigger picture:
 * Workflow only: the compliance score calculation never reads it. The scored answer
 * is {@link ComplianceControlOutcome}; a new outcome moves the status along through
 * {@link #fromOutcome} unless the client sets a status itself.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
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
     * Purpose:
     * Gives the status a control gets with an outcome: {@link ComplianceControlOutcome#TODO}
     * has not been started, {@link ComplianceControlOutcome#NOT_APPLICABLE} stays
     * not applicable, and any answered outcome is done.
     *
     * Bigger picture:
     * Keeps the workflow in step with the answers when a client changes only the
     * outcome, so nobody has to set both by hand.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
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
