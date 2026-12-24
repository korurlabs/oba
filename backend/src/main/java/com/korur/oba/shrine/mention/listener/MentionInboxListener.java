package com.korur.oba.shrine.mention.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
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
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.constant.listener.MentionInboxListenerLogConstant;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.event.MentionsAddedEvent;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;

/**
 * Purpose:
 * Tells people in their inbox that somebody mentioned them in a source they may read.
 *
 * Bigger picture:
 * It hears {@link MentionsAddedEvent} after the commit, so a rolled-back save notifies nobody, and on the inbox
 * executor, so no save waits for the inbox. The source is read again as the person who saved it, and each recipient
 * is checked on their own, so nobody learns the title of a source they cannot open. {@link InboxService} leaves out
 * the actor and agents.
 *
 * It runs without a transaction, so only loaded values of the actor and the source may be read here.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class MentionInboxListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MentionInboxListener.class);

    private final UserQueryService userQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final MentionProviderRegistry mentionProviderRegistry;
    private final InboxService inboxService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Puts one notification in the inbox of each newly mentioned user who may read the source.
     *
     * Bigger picture:
     * The inbox executor brings no logging context, so the run gets a request id of its own. A failure is logged and
     * never reaches the save, which has already committed.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param event the committed new mentions
     */
    @Async(InboxConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMentionsAdded(MentionsAddedEvent event) {
        try {
            // Give every log line of this run the same new request id and the source's organization.
            LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
            LoggingMdc.putManaged(LoggingConstant.KEY_ORGANIZATION_ID, event.organizationId().toString());
            // Record for which source and how many mentioned users the run starts.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.MENTIONS_NOTIFYING,
                    event.sourceType(), event.sourceId(), event.newUserIds().size());
            // The notification opens a page of the app the source belongs to.
            App app = event.sourceType().findApp().orElse(null);
            // Read the source as the person who saved it; without a readable source there is nothing to tell.
            MentionTargetSummary source = findReadableSource(event, app);
            // Only people who may read the source may learn its title.
            Set<UUID> readers = findReaders(event, app, source);
            // Tell the readers where they were mentioned.
            notifyReaders(event, app, source, readers);
            // Record how many mentioned users were handed to the inbox, to explain a notification somebody misses.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.MENTIONS_NOTIFIED,
                    event.sourceType(), event.sourceId(), event.newUserIds().size(), readers.size());
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: the save has committed and the mention stays visible in the source, so only
            // the notification is lost, and a re-throw on the inbox executor would reach nobody.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    MentionInboxListenerLogConstant.MENTION_NOTIFICATION_FAILED, failure, event.sourceType(),
                    event.sourceId());
        } finally {
            // The executor reuses this thread, so its next task must not log under this run's context.
            LoggingMdc.clearManagedContext();
        }
    }

    /** The source as its author may read it now, or null when nobody can be told about it. */
    private MentionTargetSummary findReadableSource(MentionsAddedEvent event, App app) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.SOURCE_FINDING,
                event.sourceType(), event.sourceId(), event.actorId());
        // A source outside every app has no page the notification could open.
        if (app == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.SOURCE_WITHOUT_APP,
                    event.sourceType(), event.sourceId());
            return null;
        }
        User actor = userQueryService.getUserEntityById(event.actorId());
        // The provider relies on its caller for both checks: an active account and access to the app.
        if (actor.getStatus() != UserStatus.ACTIVE
                || !appAccessQueryService.hasAppAccess(event.organizationId(), event.actorId(), app)) {
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.ACTOR_WITHOUT_ACCESS,
                    event.actorId(), actor.getStatus(), app, event.sourceType(), event.sourceId());
            return null;
        }
        MentionTargetSummary source = mentionProviderRegistry.findProvider(event.sourceType())
                .resolveReadable(actor, event.organizationId(), List.of(event.sourceId())).get(event.sourceId());
        // The source can be deleted or closed to its author since the save, which is no failure.
        if (source == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.SOURCE_NOT_READABLE,
                    event.sourceType(), event.sourceId(), event.actorId());
            return null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.SOURCE_FOUND,
                event.sourceType(), event.sourceId(), event.actorId());
        return source;
    }

    /** The newly mentioned users who may open the app and read the source; nobody without a source. */
    private Set<UUID> findReaders(MentionsAddedEvent event, App app, MentionTargetSummary source) {
        // Without a source nobody has to be checked; why it is missing is already logged.
        if (source == null) {
            return Set.of();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.READERS_FINDING,
                event.sourceType(), event.sourceId(), event.newUserIds().size());
        Set<UUID> appUsers = appAccessQueryService.findUserIdsWithAppAccess(event.organizationId(), app,
                event.newUserIds());
        Set<UUID> readers = mentionProviderRegistry.findProvider(event.sourceType())
                .filterReaders(event.organizationId(), event.sourceId(), appUsers);
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.READERS_FOUND,
                event.sourceType(), event.sourceId(), appUsers.size(), readers.size());
        return readers;
    }

    /** Hands the readers to the inbox with the source's label as subject, as long as the inbox accepts. */
    private void notifyReaders(MentionsAddedEvent event, App app, MentionTargetSummary source, Set<UUID> readers) {
        // Without a reader there is nobody to tell, so the inbox is not asked.
        if (readers.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.NO_READER,
                    event.sourceType(), event.sourceId());
            return;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.READERS_NOTIFYING,
                event.sourceType(), event.sourceId(), readers.size());
        String subject = source.label();
        // The inbox refuses a longer subject, and the mentioned user would then hear nothing.
        if (subject.length() > InboxConstant.SUBJECT_MAX_LENGTH) {
            int cutPosition = InboxConstant.SUBJECT_MAX_LENGTH;
            // An emoji can take two characters; half of one is unreadable, so it is dropped whole.
            if (Character.isHighSurrogate(subject.charAt(cutPosition - 1))) {
                cutPosition = cutPosition - 1;
            }
            subject = subject.substring(0, cutPosition);
        }
        inboxService.notify(new InboxNotifyCommand(event.organizationId(), event.actorId(), readers, app,
                InboxNotificationKind.MENTIONED, subject, source.path()));
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, MentionInboxListenerLogConstant.READERS_NOTIFIED,
                event.sourceType(), event.sourceId(), readers.size());
    }
}
