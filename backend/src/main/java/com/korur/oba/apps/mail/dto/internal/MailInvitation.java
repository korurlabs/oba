package com.korur.oba.apps.mail.dto.internal;

// 4. Internal
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;

/**
 * An invitation to the user, read from a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param blobId the calendar file of the mail
 * @param event  the event it invites to; its title and people never go into a log
 */
public record MailInvitation(String blobId, StalwartCalendarEvent event) {

    /**
     * Names the invitation by its file, so what the event is about cannot reach a log.
     */
    @Override
    public String toString() {
        return blobId;
    }
}
