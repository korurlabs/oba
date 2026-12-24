package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;

/**
 * Reads the signed-in user's calendar.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface MailboxCalendarQueryService {

    /**
     * Lists the events of a week, with a day to spare on both sides: the viewer's week starts and ends at another
     * moment than the week in UTC. What the user declined or the organizer called off is left out.
     *
     * @param week the Monday the week starts on
     * @return the events, in order of their start
     */
    List<MailboxEventResponse> listEvents(LocalDate week);
}
