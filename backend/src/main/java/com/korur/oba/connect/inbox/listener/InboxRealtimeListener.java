package com.korur.oba.connect.inbox.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.dto.signal.InboxUnreadSignal;
import com.korur.oba.connect.inbox.event.InboxChangedEvent;
import com.korur.oba.connect.inbox.service.InboxQueryService;
import com.korur.oba.connect.realtime.constant.RealtimeConstant;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.inbox.constant.listener.InboxRealtimeListenerLogConstant.*;

/**
 * Purpose:
 * Sends each member whose inbox changed their new unread count.
 *
 * Bigger picture:
 * It runs after the commit, so a change that is rolled back signals nothing, and on the realtime
 * executor, so no request waits for it. A failure is logged and not thrown again: the change is
 * stored, and the member's client reads the count again over REST.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class InboxRealtimeListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(InboxRealtimeListener.class);

    private final InboxQueryService inboxQueryService;
    private final RealtimeSignalBus realtimeSignalBus;
    private final LoggingService loggingService;

    @Async(RealtimeConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onInboxChanged(InboxChangedEvent event) {
        try {
            // No request stands behind this work, so its log lines get an id of their own.
            LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
            // Every log line also names the organization whose inbox changed.
            LoggingMdc.putManaged(LoggingConstant.KEY_ORGANIZATION_ID, event.organizationId().toString());
            // Record the start with the number of members to tell.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, SIGNALLING_MEMBERS, event.userIds().size());
            // Tell every member how many notifications they have left to read.
            int membersSignalled = signalEveryMember(event);
            // Record how many were told, to explain a badge that did not change.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MEMBERS_SIGNALLED, membersSignalled);
        } finally {
            // The thread is reused, so the next task must not inherit this context.
            LoggingMdc.clearManagedContext();
        }
    }

    private int signalEveryMember(InboxChangedEvent event) {
        // Record the start with the number of members who are due a count.
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, SENDING_UNREAD_COUNTS, event.userIds().size());
        // Keep both numbers, so the end of the work shows whether anyone was missed.
        int membersSignalled = 0;
        int membersFailed = 0;
        // Go through the members one by one, because each has a count of their own.
        for (UUID userId : event.userIds()) {
            try {
                // Count now and not when the inbox changed, so the badge shows the latest number.
                int unreadCount = inboxQueryService.countUnread(event.organizationId(), userId);
                // Send the count to the sessions the member has open in this organization.
                realtimeSignalBus.publishToUser(userId, event.organizationId(), InboxConstant.USER_QUEUE,
                        InboxUnreadSignal.of(unreadCount));
                // Only a member whose signal went out counts as signalled.
                membersSignalled++;
            } catch (RuntimeException failure) {
                // rule-10-no-op -- reason: the inbox change has committed and the client reads the count again over
                // REST, so only this signal is lost, and a re-throw would keep the other members from being told.
                loggingService.error(LOG_PREFIX, LogLayer.HANDLER, MEMBER_NOT_SIGNALLED, failure, userId);
                // Count the member as missed, so the closing log line shows it.
                membersFailed++;
            }
        }
        // Record how many were reached and how many were missed.
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, UNREAD_COUNTS_SENT, membersSignalled, membersFailed);
        return membersSignalled;
    }
}
