package com.korur.oba.apps.mail.dto.internal;

/**
 * An answer to an event of the user's calendar.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param uid    the id every participant's calendar knows the event by
 * @param status accepted, declined, tentative, or needs-action for none
 */
public record EventAnswer(String uid, String status) {
}
