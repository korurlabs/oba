package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.UriUtils;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.listener.TicketInboxListenerLogConstant;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.helper.TicketMentionProvider;
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;

/**
 * Purpose:
 * Tells people in their inbox that they were added as assignee of a ticket.
 *
 * Bigger picture:
 * {@link com.korur.oba.apps.kazan.ticket.service.impl.TicketServiceImpl} publishes
 * {@link TicketAssigneesAddedEvent} inside the transaction of the change. This listener runs after the
 * commit, so a rolled-back assignment notifies nobody, and on the inbox executor, so no request waits
 * for the inbox. {@link TicketAgentRoutineListener} hears the same event before the commit, where a
 * failure of the inbox would refuse the assignment.
 *
 * Assigning does not check board membership, so {@link TicketMentionProvider#filterReaders} decides who
 * may read the ticket: anyone else would get a title and a link they cannot open. {@link InboxService}
 * leaves out the actor and agents.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class TicketInboxListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketInboxListener.class);

    private final TicketMentionProvider ticketMentionProvider;
    private final InboxService inboxService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Puts one notification in the inbox of each added assignee who may read the ticket, with the
     * ticket's key and title and a link to its page.
     *
     * Bigger picture:
     * The inbox executor brings no logging context, so the run gets a request id of its own that ties
     * its log lines together; it is not the id of the request that changed the ticket. A failure is
     * logged and never reaches the change, which has already committed.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param event the committed assignment
     */
    @Async(InboxConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTicketAssigneesAdded(TicketAssigneesAddedEvent event) {
        try {
            // Give every log line of this run the same new request id and the ticket's organization.
            LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
            LoggingMdc.putManaged(LoggingConstant.KEY_ORGANIZATION_ID, event.organizationId().toString());
            // Record for which ticket and how many added users the run starts.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, TicketInboxListenerLogConstant.ASSIGNEES_NOTIFYING,
                    event.ticketId(), event.addedUserIds().size());
            // Only people who may read the ticket may learn its title.
            Set<UUID> readers = ticketMentionProvider.filterReaders(event.organizationId(), event.ticketId(),
                    event.addedUserIds());
            // The notification is called after the ticket, as short as the inbox accepts.
            String subject = buildSubject(event);
            // The key becomes one part of the link, so no character in it can lead to another page.
            String path = TicketConstant.TICKET_PATH_PREFIX
                    + UriUtils.encodePathSegment(event.ticketKey(), StandardCharsets.UTF_8);
            // Tell the readers that the ticket is now theirs.
            notifyReaders(event, readers, subject, path);
            // Record how many added users were handed to the inbox, to explain a notification somebody misses.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, TicketInboxListenerLogConstant.ASSIGNEES_NOTIFIED,
                    event.ticketId(), event.addedUserIds().size(), readers.size());
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: the assignment has committed and stays visible on the ticket in Kazan,
            // so only the notification is lost, and a re-throw on the inbox executor would reach nobody.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    TicketInboxListenerLogConstant.ASSIGNEE_NOTIFICATION_FAILED, failure, event.ticketId());
        } finally {
            // The executor reuses this thread, so its next task must not log under this run's context.
            LoggingMdc.clearManagedContext();
        }
    }

    private String buildSubject(TicketAssigneesAddedEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, TicketInboxListenerLogConstant.SUBJECT_BUILDING,
                event.ticketId());
        String subject = event.ticketKey() + TicketConstant.TICKET_LABEL_SEPARATOR + event.ticketTitle();
        // The inbox refuses a longer subject, and the assignee would then hear nothing.
        if (subject.length() > InboxConstant.SUBJECT_MAX_LENGTH) {
            int cutPosition = InboxConstant.SUBJECT_MAX_LENGTH;
            // An emoji can take two characters; half of one is unreadable, so it is dropped whole.
            if (Character.isHighSurrogate(subject.charAt(cutPosition - 1))) {
                cutPosition = cutPosition - 1;
            }
            subject = subject.substring(0, cutPosition);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, TicketInboxListenerLogConstant.SUBJECT_BUILT,
                event.ticketId(), subject.length());
        return subject;
    }

    private void notifyReaders(TicketAssigneesAddedEvent event, Set<UUID> readers, String subject, String path) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, TicketInboxListenerLogConstant.READERS_NOTIFYING,
                event.ticketId(), readers.size());
        // Without a reader there is nobody to tell, so the inbox is not asked.
        if (readers.isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, TicketInboxListenerLogConstant.NO_ASSIGNEE_MAY_READ,
                    event.ticketId(), event.addedUserIds().size());
        } else {
            inboxService.notify(new InboxNotifyCommand(event.organizationId(), event.actorId(), readers, App.KAZAN,
                    InboxNotificationKind.TICKET_ASSIGNED, subject, path));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, TicketInboxListenerLogConstant.READERS_NOTIFIED,
                event.ticketId(), readers.size());
    }
}
