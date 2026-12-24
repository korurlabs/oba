package com.korur.oba.apps.mail.dto.internal;

/**
 * An answer to an event of the user's calendar.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param eventId       the event
 * @param participantId the event's own id of the user
 * @param status        accepted, declined, tentative, or needs-action for none
 */
public record EventAnswer(String eventId, String participantId, String status) {
}
