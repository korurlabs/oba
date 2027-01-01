package com.korur.oba.apps.kaya.dutyaction.constant;

/**
 * Purpose:
 * Holds the log messages written just before a proposed action is refused. They carry ids, the error code and a count
 * only, never the kind, a value, a name or a text that the agent sent.
 *
 * Bigger picture:
 * What an agent proposes may repeat what a customer wrote, so refused input must not reach a log line either. Kept
 * final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
public final class DutyActionProposalExceptionLogConstant {

    private DutyActionProposalExceptionLogConstant() {
    }

    public static final String PROPOSAL_NOT_ALLOWED = "Proposed action of agent run {} is refused with {}";
    public static final String ACTION_NOT_PROPOSABLE_AGAIN = "Agent run {} may not repeat an action of duty {}: {}";
    public static final String RUN_FULL = "Agent run {} has no room for another proposed action, proposals: {}";
}
