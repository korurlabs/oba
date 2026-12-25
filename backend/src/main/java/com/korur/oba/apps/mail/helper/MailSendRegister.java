package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Knows which mails this server is sending, and which ones it handed over without an answer. The mail server may still
 * be working on those, and a second request that finds nothing yet would send the mail twice.
 *
 * It knows only what went through this one server since it started. For every other request the mail server compares
 * the state of the mailbox, and refuses a mail when another one was sent since.
 *
 * Each method logs once, at its end: it only reads or changes memory, so nothing can happen in between.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Component
@RequiredArgsConstructor
public class MailSendRegister {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailSendRegister.class);

    private final Set<String> inHand = ConcurrentHashMap.newKeySet();
    private final Map<String, Instant> unsettledUntil = new ConcurrentHashMap<>();

    private final LoggingService loggingService;
    private final Clock clock;

    /**
     * Takes a mail in hand, for one request at a time.
     *
     * @param messageId the id it carries
     * @return whether no other request has it in hand
     */
    public boolean take(String messageId) {
        // Of two requests at the same moment only one gets it
        boolean isTaken = inHand.add(messageId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.SENDING_TAKEN, messageId,
                isTaken);
        return isTaken;
    }

    /**
     * Lets go of a mail, so the next request with its id can look what became of it.
     *
     * @param messageId the id it carries
     */
    public void release(String messageId) {
        // The request has its answer, or knows that there is none
        inHand.remove(messageId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.SENDING_RELEASED, messageId);
    }

    /**
     * Remembers for a while that the mail server may still be sending a mail.
     *
     * @param messageId the id it carries
     */
    public void markUnsettled(String messageId) {
        // The period starts now, when the answer failed to come
        Instant now = Instant.now(clock);
        // What the server was given before that is long done or lost
        forgetPast(now);
        // By then it is in Sent, or never will be
        unsettledUntil.put(messageId, now.plus(MailboxConstant.SENDING_SETTLE_PERIOD));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.SENDING_MARKED, messageId);
    }

    /**
     * Forgets that a sending was open, because the mail was found.
     *
     * @param messageId the id it carries
     */
    public void settle(String messageId) {
        // The user may call it back and send it again
        unsettledUntil.remove(messageId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.SENDING_SETTLED, messageId);
    }

    /**
     * Tells whether a mail can be sent without the danger of sending it twice.
     *
     * @param messageId the id it carries
     * @return whether no earlier request may still be at work
     */
    public boolean isSettled(String messageId) {
        // Empty for almost every mail
        Instant until = unsettledUntil.get(messageId);
        // A while after the last sign of it there is nothing left to wait for
        boolean isSettled = isPast(until);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.SENDING_CHECKED, messageId,
                isSettled);
        return isSettled;
    }

    private void forgetPast(Instant now) {
        Iterator<Instant> ends = unsettledUntil.values().iterator();
        // Otherwise the memory would only ever grow
        while (ends.hasNext()) {
            // Past its end nothing waits for it any more
            if (now.isAfter(ends.next())) {
                ends.remove();
            }
        }
    }

    private boolean isPast(Instant until) {
        // Without a time nothing was open
        return until == null || Instant.now(clock).isAfter(until);
    }
}
