package com.korur.oba.apps.kazan.pullrequestapproval.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.regex.Pattern;

// 4. Internal

/**
 * Constants for the alerts on approval checks without an approval: the round's interval, the
 * overlap of the closed pull request read, the alert map system, the incident keys and the ticket
 * texts.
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

    /**
     * How far before the repository's mark a round starts reading closed
     * pull requests. It covers a clock difference between oba and GitHub,
     * which sets the time a pull request last changed; a pull request read
     * twice costs one more call, because its check runs raise nothing again.
     */
    public static final Duration CLOSED_READ_OVERLAP = Duration.ofMinutes(15);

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
     * Prefix of the incident key of a head whose approval check runs exceed
     * the read limit, followed by the head commit, so one head has one open
     * incident ticket. With the 40 characters of the commit it fits the
     * 64 characters of a ticket's incident key.
     */
    public static final String LIMIT_INCIDENT_KEY_PREFIX = "approval-check-limit-";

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
            + "approvals App that no approval stored in Operate explains. A ruleset that requires this check accepts "
            + "it, so the pull request can merge without a person's approval. Whoever posted it holds the approvals "
            + "App's private key.";
    public static final String DESCRIPTION_ACTION = "Rotate the approvals App's private key, find out who could reach "
            + "it, and check whether the pull request merged on this check.";
    public static final String LIMIT_TITLE_PREFIX = "Too many Kazan human approval checks to read on ";
    public static final String LIMIT_DESCRIPTION_INTRO = "The commit carries more \"Kazan human approval\" check "
            + "runs from the approvals App than oba reads, so a passing one that no approval stored in Operate "
            + "explains may be among those not read. One approval posts one check run, so this many were posted "
            + "with the approvals App's private key outside Operate.";
    public static final String LIMIT_DESCRIPTION_ACTION = "Rotate the approvals App's private key, find out who could "
            + "reach it, list the commit's check runs on GitHub, and check whether the pull request merged.";
    public static final String LABEL_REPOSITORY = "Repository: ";
    public static final String LABEL_PULL_REQUEST = "Pull request: ";
    public static final String LABEL_COMMIT = "Commit: ";
    public static final String LABEL_CHECK_RUN = "Check run ID: ";
    public static final String LABEL_EXTERNAL_ID = "External ID: ";
    public static final String NO_EXTERNAL_ID = "none";
    public static final String LINE_BREAK = "\n";
    public static final String SECTION_BREAK = "\n\n";
}
