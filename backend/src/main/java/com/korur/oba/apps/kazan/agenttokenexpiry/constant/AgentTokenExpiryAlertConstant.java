package com.korur.oba.apps.kazan.agenttokenexpiry.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;

// 4. Internal

/**
 * Constants for the alerts that an agent's token ends soon: the daily run, how long before its
 * end a token is alerted on, the alert map system, the incident key and the ticket texts.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentTokenExpiryAlertConstant {

    private AgentTokenExpiryAlertConstant() {
        // Private constructor to prevent instantiation
    }

    // ── Schedule ────────────────────────────────────────────────────────────

    /**
     * When the daily run starts, in the scheduler zone (UTC): early in the European working day,
     * so the ticket is seen the day it opens.
     */
    public static final String RUN_CRON = "0 0 7 * * *";

    /**
     * How long before its end a token is alerted on. A token is issued for 365 days, so the alert
     * comes in its last month; a token that entered this window while no run succeeded is
     * alerted on by the next run that does.
     */
    public static final Duration ALERT_LEAD = Duration.ofDays(30);

    // ── Incident ────────────────────────────────────────────────────────────

    /**
     * Alert map system key whose board receives the incident; without a route for it, the
     * organization's default board does.
     */
    public static final String INCIDENT_SYSTEM = "agents";

    /**
     * Prefix of the incident key, followed by the token's ID, so one token has one open incident
     * ticket. With the 36 characters of the ID it fits the 64 characters of a ticket's incident
     * key.
     */
    public static final String INCIDENT_KEY_PREFIX = "agent-token-expiry-";

    public static final String TITLE_TOKEN_PREFIX = "Token of agent ";
    public static final String TITLE_CLOUD_KEY_PREFIX = "Cloud key of agent ";
    public static final String TITLE_ENDS_ON = " ends on ";
    public static final String DESCRIPTION_TOKEN_INTRO = "The token that the agent's session uses to call Oba "
            + "ends soon. From then on Oba refuses every call made with it, so the agent stops working.";
    public static final String DESCRIPTION_CLOUD_KEY_INTRO = "The agent's cloud key for the Agents app ends soon. From "
            + "then on the Agents app refuses it, so the agent can no longer take or report its runs and its "
            + "sessions are no longer recorded.";
    public static final String DESCRIPTION_TOKEN_ACTION = "Issue a new token in the organization's agent settings "
            + "and put it where the agent's session reads its token. The new token replaces this one at once.";
    public static final String DESCRIPTION_CLOUD_KEY_ACTION = "Issue a new cloud key for the agent in the Agents app and "
            + "put it where the agent's runs read their key. The new key replaces this one at once.";
    public static final String LABEL_AGENT = "Agent: ";
    public static final String LABEL_OWNER = "Owner: ";
    public static final String LABEL_TOKEN = "Token: ";
    public static final String LABEL_ENDS_AT = "Ends at: ";
    public static final String NO_OWNER = "none";
    public static final String TOKEN_PREFIX_ELLIPSIS = "...";
    public static final String LINE_BREAK = "\n";
    public static final String SECTION_BREAK = "\n\n";
}
