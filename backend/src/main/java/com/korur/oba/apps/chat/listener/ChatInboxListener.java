package com.korur.oba.apps.chat.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.constant.listener.ChatListenerLogConstant;
import com.korur.oba.apps.chat.event.ChatPushRequestedEvent;
import com.korur.oba.apps.chat.helper.ChatTextHelper;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.connect.push.enums.PushKind;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;

/**
 * Purpose:
 * Tells people in their inbox that a chat message mentions them or asks them for a review.
 *
 * Bigger picture:
 * {@link com.korur.oba.apps.chat.service.impl.ChatMessageServiceImpl} publishes
 * {@link ChatPushRequestedEvent} inside the sending transaction, with only readers of the channel as
 * recipients. This listener runs after the commit, so a rolled-back message notifies nobody, and on the
 * inbox executor, so no request waits for the inbox. {@link ChatPushListener} hears the same event for
 * phones, on an executor of its own.
 *
 * Only a direct mention and a review request ask something of one person, so replies, everyone, here
 * and direct messages that mention nobody stay out of the inbox. Access to the conversation's app (Kazan
 * for the daily updates and pull requests channels, Chat for every other conversation) is read again after
 * the commit, because the notification carries that app's content, and the notification belongs to it. {@link InboxService} leaves out the author and
 * agents.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class ChatInboxListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatInboxListener.class);

    // The helper adds a suffix on top of the maximum, and the inbox refuses a subject over the maximum.
    private static final String NO_SUBJECT_SUFFIX = "";

    private final AppAccessQueryService appAccessQueryService;
    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatTextHelper chatTextHelper;
    private final InboxService inboxService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Puts one notification in the inbox of each mentioned person and each reviewer who may open the
     * conversation's app, with the name of the conversation and a link to the message.
     *
     * Bigger picture:
     * The inbox executor brings no logging context, so the run gets a request id of its own that ties
     * its log lines together; it is not the id of the request that sent the message. A failure is logged
     * and never reaches the message, which has already committed. Mentions go first, so when they fail
     * the reviewers are not told either, and the one error line covers both.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param event the committed message and its recipients
     */
    @Async(InboxConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPushRequested(ChatPushRequestedEvent event) {
        try {
            // Give every log line of this run the same new request id and the message's organization.
            LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
            LoggingMdc.putManaged(LoggingConstant.KEY_ORGANIZATION_ID, event.organizationId().toString());
            // Record for which message and how many recipients the run starts.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_NOTIFYING,
                    event.messageId(), event.recipients().size());
            // Only a direct mention or a review request belongs in the inbox.
            Set<UUID> mentionedPeopleAndReviewers = selectMentionedPeopleAndReviewers(event);
            // The conversation belongs to Kazan when it is a purpose channel, to Chat otherwise.
            App app = chatChannelQueryService.findReaderApp(event.channelId());
            // Only people who may still open that app may learn what the conversation is called.
            Set<UUID> peopleWithApp = appAccessQueryService.findUserIdsWithAppAccess(event.organizationId(), app,
                    mentionedPeopleAndReviewers);
            // The people who were mentioned get a different notification from the reviewers.
            Set<UUID> mentionedPeople = selectPeopleWithApp(event, peopleWithApp, PushKind.MENTION);
            // The reviewers are told that their review is asked for.
            Set<UUID> reviewers = selectPeopleWithApp(event, peopleWithApp, PushKind.REVIEW);
            // The notification is called after the conversation, as short as the inbox accepts.
            String subject = chatTextHelper.truncate(event.conversation(), InboxConstant.SUBJECT_MAX_LENGTH,
                    NO_SUBJECT_SUFFIX);
            // The link opens the message where it was written, in the channel or in the thread.
            String path = buildPath(event);
            // Tell the mentioned people that somebody named them.
            notifyPeople(event, app, InboxNotificationKind.CHAT_MENTION, mentionedPeople, subject, path);
            // Tell the reviewers that a pull request waits for them.
            notifyPeople(event, app, InboxNotificationKind.REVIEW_REQUESTED, reviewers, subject, path);
            // Record how many people were handed to the inbox, to explain a notification somebody misses.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_NOTIFIED,
                    event.messageId(), mentionedPeople.size(), reviewers.size());
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: the message has committed and stays visible in its conversation,
            // so only the notification is lost, and a re-throw on the inbox executor would reach nobody.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_INBOX_NOTIFY_FAILED,
                    failure, event.channelId(), event.threadId(), event.messageId());
        } finally {
            // The executor reuses this thread, so its next task must not log under this run's context.
            LoggingMdc.clearManagedContext();
        }
    }

    private Set<UUID> selectMentionedPeopleAndReviewers(ChatPushRequestedEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_RECIPIENTS_SELECTING,
                event.messageId(), event.recipients().size());
        Set<UUID> mentionedPeopleAndReviewers = new LinkedHashSet<>();
        // Look at why the message calls on each recipient.
        for (Map.Entry<UUID, PushKind> recipient : event.recipients().entrySet()) {
            // Note who is mentioned or asked for a review; every other reason is for phones only.
            if (recipient.getValue() == PushKind.MENTION || recipient.getValue() == PushKind.REVIEW) {
                mentionedPeopleAndReviewers.add(recipient.getKey());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_RECIPIENTS_SELECTED,
                event.messageId(), mentionedPeopleAndReviewers.size());
        return mentionedPeopleAndReviewers;
    }

    private Set<UUID> selectPeopleWithApp(ChatPushRequestedEvent event, Set<UUID> peopleWithApp,
                                          PushKind kind) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_KIND_SELECTING,
                event.messageId(), kind, peopleWithApp.size());
        Set<UUID> people = new LinkedHashSet<>();
        // Look at why the message calls on each recipient.
        for (Map.Entry<UUID, PushKind> recipient : event.recipients().entrySet()) {
            // Note who is called on for this reason and may open the conversation's app.
            if (recipient.getValue() == kind && peopleWithApp.contains(recipient.getKey())) {
                people.add(recipient.getKey());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_KIND_SELECTED,
                event.messageId(), kind, people.size());
        return people;
    }

    private String buildPath(ChatPushRequestedEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_PATH_BUILDING,
                event.messageId());
        String path;
        // A message without a thread stands in the channel itself; a reply is only shown inside its thread.
        if (event.threadId() == null) {
            path = String.format(ChatConstant.INBOX_CHANNEL_MESSAGE_PATH, event.channelId(), event.messageId());
        } else {
            path = String.format(ChatConstant.INBOX_THREAD_MESSAGE_PATH, event.channelId(), event.threadId(),
                    event.messageId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_PATH_BUILT,
                event.messageId(), path.length());
        return path;
    }

    private void notifyPeople(ChatPushRequestedEvent event, App app, InboxNotificationKind kind,
                              Set<UUID> people, String subject, String path) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_KIND_NOTIFYING,
                event.messageId(), kind, people.size());
        // Without people of this kind there is nobody to tell, so the inbox is not asked.
        if (people.isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_KIND_SKIPPED,
                    event.messageId(), kind);
        } else {
            inboxService.notify(new InboxNotifyCommand(event.organizationId(), event.authorId(), people, app, kind,
                    subject, path));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_INBOX_KIND_NOTIFIED,
                event.messageId(), kind, people.size());
    }
}
