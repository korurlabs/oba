package com.korur.oba.apps.kazan.pullrequestapproval.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.regex.Pattern;

// 4. Internal

/**
 * Constants for the alerts on approval checks without an approval: the round's interval, the
 * alert map system, the incident key and the ticket texts.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PullRequestApprovalCheckAlertConstant {

    private PullRequestApprovalCheckAlertConstant() {
        // Private constructor to prevent instantiation
    }

    // ── Schedule ────────────────────────────────────────────────────────────

    /**
     * Time between two rounds, and before the first one after startup.
     */
    public static final String RECONCILIATION_INTERVAL = "PT15M";

    // ── Incident ────────────────────────────────────────────────────────────

    /**
     * Alert map system key whose board receives the incident; without a route
     * for it, the organization's default board does.
     */
    public static final String INCIDENT_SYSTEM = "github";

    /**
     * Prefix of the incident key, followed by GitHub's check run ID, so one
     * check run has one open incident ticket.
     */
    public static final String INCIDENT_KEY_PREFIX = "approval-check-";

    /**
     * Most characters of a check run's external ID the ticket shows. Whoever
     * posted the check chose it, so the ticket shows only this much of it,
     * after the {@link #EXTERNAL_ID_UNSAFE_CHARACTERS} are removed.
     */
    public static final int EXTERNAL_ID_MAX_LENGTH = 100;

    /**
     * Characters removed from an external ID before the ticket shows it: all
     * but those of an approval ID and of plain references, so the text cannot
     * carry a link or formatting into the ticket.
     */
    public static final Pattern EXTERNAL_ID_UNSAFE_CHARACTERS = Pattern.compile("[^A-Za-z0-9._:-]");

    public static final String TITLE_PREFIX = "Kazan human approval check without an approval on ";
    public static final String TITLE_NUMBER_SEPARATOR = " #";
    public static final String DESCRIPTION_INTRO = "GitHub shows a passing \"Kazan human approval\" check from the "
            + "approvals App that no approval stored in Kazan explains. A ruleset that requires this check accepts "
            + "it, so the pull request can merge without a person's approval. Whoever posted it holds the approvals "
            + "App's private key.";
    public static final String DESCRIPTION_ACTION = "Rotate the approvals App's private key, find out who could reach "
            + "it, and check whether the pull request merged on this check.";
    public static final String LABEL_REPOSITORY = "Repository: ";
    public static final String LABEL_PULL_REQUEST = "Pull request: ";
    public static final String LABEL_COMMIT = "Commit: ";
    public static final String LABEL_CHECK_RUN = "Check run ID: ";
    public static final String LABEL_EXTERNAL_ID = "External ID: ";
    public static final String NO_EXTERNAL_ID = "none";
    public static final String LINE_BREAK = "\n";
    public static final String SECTION_BREAK = "\n\n";
}
