package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.request.MailboxEventQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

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
     * Lists the events that have a part in a period. What the user declined or the organizer called off is left out.
     *
     * @param request the period, and the user's time zone
     * @return the events, in order of their start
     * @throws ValidationException VAL_PERIOD_INVALID when the period is none, or longer than a calendar shows
     */
    List<MailboxEventResponse> listEvents(MailboxEventQueryRequest request);
}
