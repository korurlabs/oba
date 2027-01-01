package com.korur.oba.apps.kaya.dutyaction.constant.service;

/**
 * Purpose:
 * Holds the log messages of the services that store and read proposed actions. They carry ids and counts only, never
 * a part of a proposal.
 *
 * Bigger picture:
 * What an agent proposes may repeat what a customer wrote, so it must never reach a log line. Kept final with a
 * private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
public final class DutyActionProposalServiceLogConstant {

    private DutyActionProposalServiceLogConstant() {
    }

    public static final String ACTION_PROPOSING = "Proposing an action for agent run {}";
    public static final String PROPOSAL_STORED = "Stored proposed action {} of duty {} from agent run {}";
    public static final String ACTION_PROPOSED = "Proposed an action for agent run {}";
    public static final String VALUES_COPYING = "Copying the values of the action that agent run {} proposes";
    public static final String VALUES_COPIED = "Copied the values of the action that agent run {} proposes, values: {}";
    public static final String LATEST_VERDICT_FINDING = "Finding the verdict on the action that agent run {} repeats";
    public static final String LATEST_VERDICT_FOUND = "Looked up the verdict on the action that agent run {} repeats";
    public static final String NEXT_ATTEMPT_SELECTING = "Numbering the action that agent run {} proposes";
    public static final String NEXT_ATTEMPT_SELECTED = "Numbered the action that agent run {} proposes, attempt: {}";
    public static final String REVIEWER_AGENT_READING = "Reviewer agent {} reads proposed action {}";
    public static final String REVIEWER_AGENT_READ = "Reviewer agent {} has read proposed action {}";
    public static final String UNAPPROVED_ACTIONS_READING = "Reading the latest unapproved actions of duty {}";
    public static final String UNAPPROVED_ACTIONS_READ = "Read the latest unapproved actions of duty {}, actions: {}";
}
