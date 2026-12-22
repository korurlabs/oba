package com.korur.oba.apps.kazan.ticket.constant.helper;

/**
 * Purpose:
 * Holds the log messages of the ticket expiration recipient helper, which decides who is reminded of an expiration
 * ticket.
 *
 * Bigger picture:
 * Arguments are ticket ids and counts only, never an email address, so a reminder an admin received can be traced
 * back to the ticket it came from. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class TicketExpirationRecipientHelperLogConstant {

    private TicketExpirationRecipientHelperLogConstant() {
    }

    // Logged when the people to remind of a ticket with a due step are looked up.
    public static final String RESOLVING_RECIPIENTS = "Resolving the people to remind of ticket {}";

    // Logged when the active human assignees and reviewers of a ticket are picked.
    public static final String ACTIVE_HUMANS_SELECTING = "Selecting the active humans on ticket {}: assignees={}, "
            + "reviewers={}";

    // Logged when the active human assignees and reviewers of a ticket are known.
    public static final String ACTIVE_HUMANS_SELECTED = "Selected the active humans on ticket {}: people={}";

    // Logged when the ids of the people on the ticket are gathered for one Kazan access check.
    public static final String KAZAN_ACCESS_CHECKS_SELECTING = "Selecting the people to check for Kazan access: "
            + "people={}";

    // Logged when the ids to check for Kazan access are collected.
    public static final String KAZAN_ACCESS_CHECKS_SELECTED = "Selected the people to check for Kazan access: "
            + "ids={}";

    // Logged when the people without Kazan access are dropped.
    public static final String PEOPLE_WITH_KAZAN_ACCESS_SELECTING = "Selecting the people with Kazan access: "
            + "people={}, withAccess={}";

    // Logged when the people who can still open the ticket are known.
    public static final String PEOPLE_WITH_KAZAN_ACCESS_SELECTED = "Selected the people with Kazan access: "
            + "kept={}";

    // Logged when it is decided whether the organization's OWNERs and ADMINs are reminded instead.
    public static final String ADMIN_FALLBACK_SELECTING = "Selecting whether ticket {} falls back to the "
            + "organization's OWNERs and ADMINs: peopleWhoCanAct={}";

    // Logged when the people to remind are known, after the fallback was decided.
    public static final String ADMIN_FALLBACK_SELECTED = "Selected whether ticket {} falls back to the "
            + "organization's OWNERs and ADMINs: recipients={}";

    // Logged when nobody on the ticket can act, so the organization's OWNERs and ADMINs are reminded instead.
    public static final String FALLING_BACK_TO_ADMINS = "Nobody on ticket {} can act, reminding the organization's "
            + "OWNERs and ADMINs instead: admins={}";

    // Logged when the people to remind of a ticket are known.
    public static final String RECIPIENTS_RESOLVED = "Resolved the people to remind of ticket {}: recipients={}";
}
