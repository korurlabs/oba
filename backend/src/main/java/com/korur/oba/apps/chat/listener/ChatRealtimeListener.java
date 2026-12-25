package com.korur.oba.apps.chat.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.constant.listener.ChatListenerLogConstant;
import com.korur.oba.apps.chat.dto.response.ChatMessageResponse;
import com.korur.oba.apps.chat.dto.response.ChatUnreadResponse;
import com.korur.oba.apps.chat.dto.signal.ChatChannelSignal;
import com.korur.oba.apps.chat.dto.signal.ChatMessageSignal;
import com.korur.oba.apps.chat.dto.signal.ChatPinSignal;
import com.korur.oba.apps.chat.dto.signal.ChatPresenceSignal;
import com.korur.oba.apps.chat.dto.signal.ChatReactionSignal;
import com.korur.oba.apps.chat.dto.signal.ChatReadReceiptSignal;
import com.korur.oba.apps.chat.dto.signal.ChatSpaceSignal;
import com.korur.oba.apps.chat.dto.signal.ChatThreadMembershipSignal;
import com.korur.oba.apps.chat.dto.signal.ChatThreadSignal;
import com.korur.oba.apps.chat.dto.signal.ChatUnreadSignal;
import com.korur.oba.apps.chat.dto.signal.ChatVoiceStateSignal;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.event.ChatChannelChangedEvent;
import com.korur.oba.apps.chat.event.ChatMessageChangedEvent;
import com.korur.oba.apps.chat.event.ChatNotificationsChangedEvent;
import com.korur.oba.apps.chat.event.ChatReactionChangedEvent;
import com.korur.oba.apps.chat.event.ChatReadStateChangedEvent;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.event.ChatThreadChangedEvent;
import com.korur.oba.apps.chat.event.ChatVoiceChangedEvent;
import com.korur.oba.apps.chat.helper.ChatSpaceAccessHelper;
import com.korur.oba.apps.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatThreadMemberRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatMessageQueryService;
import com.korur.oba.apps.chat.service.ChatReadStateQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatVoiceQueryService;
import com.korur.oba.connect.realtime.constant.RealtimeConstant;
import com.korur.oba.connect.realtime.dto.RealtimeSignal;
import com.korur.oba.connect.realtime.event.RealtimePresenceChangedEvent;
import com.korur.oba.connect.realtime.service.RealtimeSessionRegistry;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.connect.realtime.util.RealtimeDestinationUtil;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Turns committed chat changes into realtime signals.
 *
 * Bigger picture:
 * Messages, pins, reactions and threads go to the topic of their channel,
 * which only the channel's readers may subscribe to; moved read positions go
 * to the channel's read receipt topic, which has the same readers. A new or edited message
 * carries its reader-neutral copy, which every subscriber may read; every
 * other signal holds IDs and flags only, and each client reads the message or
 * thread for itself. Presence and the changes of the channels without a
 * space, which every member reads, go to the organization topic. Per-user
 * state goes to the user's own queue: the unread counts of the readers a new
 * or deleted message or a changed mention concerns, thread membership
 * changes, and the changes of space channels, direct messages and group
 * chats, which only their readers may know of.
 *
 * Every handler runs after the commit, so a rolled-back write signals nothing,
 * and on the realtime executor, so neither the request thread nor its
 * database connection waits for the fan-out. Unread counts are pushed only to
 * readers of the channel who are online in the organization, with one query
 * for all of them. Three handlers run on the calling thread instead: the
 * checks of open subscriptions after a channel change and after a space
 * change, which a full realtime executor would refuse, and the presence
 * signal, which keeps one member's online and offline signals in order.
 *
 * A failure here is logged at error and not re-thrown: the change has
 * committed and the request succeeded, so there is nothing to roll back. One
 * failing recipient does not stop the others, and every client re-reads its
 * counts and newest messages on each (re)connect and through REST, which is
 * the recovery path for a lost signal.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-25
 */
@Component
@RequiredArgsConstructor
public class ChatRealtimeListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatRealtimeListener.class);

    private final RealtimeSignalBus realtimeSignalBus;
    private final RealtimeSessionRegistry realtimeSessionRegistry;
    private final ChatReadStateQueryService chatReadStateQueryService;
    private final ChatMessageQueryService chatMessageQueryService;
    private final ChatThreadMemberRepository chatThreadMemberRepository;
    private final ChatChannelRepository chatChannelRepository;
    private final ChatChannelMemberRepository chatChannelMemberRepository;
    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatVoiceQueryService chatVoiceQueryService;
    private final ChatSpaceQueryService chatSpaceQueryService;
    private final ChatSpaceAccessHelper chatSpaceAccessHelper;
    private final LoggingService loggingService;

    /**
     * Signals a created, edited, deleted, pinned or unpinned message to the
     * readers of its channel. A created or deleted message also changes the
     * unread counts of the readers it concerns: every online reader for a
     * channel message, the thread's online members who still read the channel
     * for a thread message. A new
     * message leaves its author's counts alone; a deleted one does not, since
     * replies to it stop notifying its author.
     *
     * A created or edited message goes out with its reader-neutral copy when
     * one can be built, so open clients need not read it again, and always
     * with its version while it exists, so a client that must read it itself
     * can still tell whether the copy it holds is current.
     *
     * @param event the committed change
     */
    @Async(RealtimeConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMessageChanged(ChatMessageChangedEvent event) {
        RealtimeSignal signal = switch (event.type()) {
            case CREATED -> messageSignal(ChatConstant.SIGNAL_MESSAGE_CREATED, event);
            case UPDATED -> messageSignal(ChatConstant.SIGNAL_MESSAGE_UPDATED, event);
            case DELETED -> ChatMessageSignal.of(ChatConstant.SIGNAL_MESSAGE_DELETED, event);
            case PINNED -> ChatPinSignal.of(event, true);
            case UNPINNED -> ChatPinSignal.of(event, false);
        };
        publishToChannel(event.organizationId(), event.channelId(), signal, event.type().name(), event.messageId());

        if (event.type() == ChatMessageChangedEvent.Type.CREATED) {
            pushUnread(event.organizationId(), event.channelId(), event.threadId(), event.authorId(),
                    event.messageId());
        } else if (event.type() == ChatMessageChangedEvent.Type.DELETED) {
            pushUnread(event.organizationId(), event.channelId(), event.threadId(), null, event.messageId());
        }
    }

    /**
     * Pushes fresh unread counts after an edit changed whom a message
     * notifies: to every reader the conversation reaches, but the author,
     * when the everyone mention was added or removed, else to the users who
     * gained or lost a mention. Mentions name readers of the channel only, and
     * a user's counts hold only the channels the user reads, so those users
     * need no channel check here.
     *
     * @param event the committed change
     */
    @Async(RealtimeConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotificationsChanged(ChatNotificationsChangedEvent event) {
        if (event.broadcast()) {
            pushUnread(event.organizationId(), event.channelId(), event.threadId(), event.authorId(),
                    event.messageId());
        } else {
            pushUnreadTo(event.organizationId(), event.userIds(), event.threadId(), event.messageId());
        }
    }

    /**
     * Signals a created or changed thread to the readers of its channel, and a joined or
     * left thread to the users concerned. A changed auto-archive window, a
     * status change and a reply that revives an archived thread can each add
     * the thread to or drop it from the unread counts, which hold active
     * threads only, so its online members get fresh unread counts on every
     * update; so does a user who left, whose count loses the thread.
     *
     * @param event the committed change
     */
    @Async(RealtimeConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onThreadChanged(ChatThreadChangedEvent event) {
        switch (event.type()) {
            case CREATED -> publishToChannel(event.organizationId(), event.channelId(),
                    ChatThreadSignal.of(ChatConstant.SIGNAL_THREAD_CREATED, event), event.type().name(),
                    event.threadId());
            case UPDATED -> {
                publishToChannel(event.organizationId(), event.channelId(),
                        ChatThreadSignal.of(ChatConstant.SIGNAL_THREAD_UPDATED, event), event.type().name(),
                        event.threadId());
                pushUnread(event.organizationId(), event.channelId(), event.threadId(), null, event.threadId());
            }
            case MEMBERS_JOINED -> publishMembership(event, true);
            case MEMBER_LEFT -> {
                publishMembership(event, false);
                pushUnreadTo(event.organizationId(), event.userIds(), event.threadId(), event.threadId());
            }
        }
    }

    /**
     * Signals an added or removed reaction to the readers of the message's
     * channel.
     *
     * @param event the committed change
     */
    @Async(RealtimeConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReactionChanged(ChatReactionChangedEvent event) {
        publishToChannel(event.organizationId(), event.channelId(), ChatReactionSignal.of(event),
                ChatConstant.SIGNAL_REACTION_CHANGED, event.messageId());
    }

    /**
     * Signals a created, changed or deleted channel, or a changed member list,
     * so the clients that list the channel reload their channel list.
     *
     * A change of a channel without a space goes to the organization topic,
     * since every member reads it. A change of a space channel goes to the
     * user queues of the space's readers only, so no one else learns of the
     * channel. A change of a direct message or group chat goes to the user
     * queues of its members. The users just added or removed, and the readers
     * of the space a channel moved out of, hear of it too. The run logs under
     * its own request id and the channel's organization.
     *
     * The open subscriptions the change may end are checked by
     * {@link #onChannelAccessChanged(ChatChannelChangedEvent)}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     * @param event the committed change
     */
    @Async(RealtimeConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onChannelChanged(ChatChannelChangedEvent event) {
        try {
            // Give every log line of this run the same new request id and the channel's organization.
            LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
            LoggingMdc.putManaged(LoggingConstant.KEY_ORGANIZATION_ID, event.organizationId().toString());
            // The signal the clients receive for this change.
            ChatChannelSignal signal = ChatChannelSignal.of(event);
            boolean organizationWide;
            Set<UUID> recipients;
            try {
                // The channel as it was changed, a deleted one included, tells whose business the change is.
                Optional<ChatChannel> channel = findChangedChannel(event);
                // Every member reads a channel without a space, so its change goes to the organization topic.
                organizationWide = isOrganizationWide(channel);
                // The users told in their own queues; nobody for a channel every member reads.
                recipients = findChannelChangeRecipients(event, channel, organizationWide);
            } catch (RuntimeException failure) {
                // rule-10-no-op -- reason: the change has committed and clients see it on their next reload,
                // and a re-throw on the realtime executor would reach nobody.
                loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                        ChatExceptionLogConstant.CHAT_CHANNEL_SIGNAL_PUBLISH_FAILED,
                        failure, event.type(), event.organizationId(), event.channelId());
                return;
            }
            // The organization topic for a channel every member reads, the recipients' own queues otherwise.
            publishToReaders(event.organizationId(), organizationWide, recipients, signal,
                    ChatConstant.SIGNAL_CHANNEL_CHANGED, event.channelId());
        } finally {
            // The executor reuses this thread, so its next task must not log under this run's context.
            LoggingMdc.clearManagedContext();
        }
    }

    /**
     * Checks again the open subscriptions of the users a channel change may
     * have cut off from the channel's topic. A removal, a move and a deletion
     * can end a user's right to read the channel while subscribed: the removed
     * users are checked, the readers of the space a channel moved out of, or
     * for a deletion every user online in the organization.
     *
     * Runs on the committing thread, as
     * {@link RealtimeSessionRegistry#onAccessRevoked} does, and not on the
     * realtime executor: that executor refuses work once its queue is full, and
     * a refused check would leave a reader who lost access subscribed to the
     * channel's topic.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param event the committed change
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onChannelAccessChanged(ChatChannelChangedEvent event) {
        revalidate(event);
    }

    /**
     * Signals a created, renamed or deleted space, or a changed member list
     * or set of organization groups, so the clients that show it reload their
     * spaces and channels. It goes to the user queues of the space's readers,
     * the users the change concerns (for a deletion the readers it had) and
     * the online owners and admins, who see every space; nobody else learns
     * of the space. A lookup that fails tells nobody.
     *
     * The open subscriptions a removal may end are checked by
     * {@link #onSpaceAccessChanged(ChatSpaceChangedEvent)}; a deleted space
     * held no channel, so a deletion needs no such check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param event the committed change
     */
    @Async(RealtimeConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSpaceChanged(ChatSpaceChangedEvent event) {
        try {
            // Give every log line of this run the same new request id and the space's organization.
            LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
            LoggingMdc.putManaged(LoggingConstant.KEY_ORGANIZATION_ID, event.organizationId().toString());
            // Record which space changed and how.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_SPACE_CHANGE_SIGNALING,
                    event.spaceId(), event.type());
            // The space's readers, the users the change concerns and the online owners and admins; nobody when the lookup fails.
            Set<UUID> recipients = findSpaceChangeRecipients(event);
            // A space is never read by the whole organization, so the signal goes to each recipient's own queue.
            publishToReaders(event.organizationId(), false, recipients, ChatSpaceSignal.of(event),
                    ChatConstant.SIGNAL_SPACE_CHANGED, event.spaceId());
            // Record how many users were told.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_SPACE_CHANGE_SIGNALED,
                    event.spaceId(), recipients.size());
        } finally {
            // The executor reuses this thread, so its next task must not log under this run's context.
            LoggingMdc.clearManagedContext();
        }
    }

    /**
     * Checks again the open subscriptions of the users who lost a space: a
     * removal, by name, of an organization group or from an assigned group,
     * can end their right to read the space's channels while subscribed to
     * their topics. A deleted space held no channel, so a deletion needs no
     * such check.
     *
     * Runs on the committing thread, for the reason given on
     * {@link #onChannelAccessChanged(ChatChannelChangedEvent)}. A failed
     * check is logged; the user's next subscribe is authorized again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param event the committed change
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSpaceAccessChanged(ChatSpaceChangedEvent event) {
        // Record which space changed and how.
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_SPACE_ACCESS_REVALIDATING,
                event.spaceId(), event.type());
        // Only a removal can end a user's right to read the space's channels.
        List<UUID> usersWhoMayHaveLostTheSpace = selectUsersWhoMayHaveLostTheSpace(event);
        // A failed check is logged and ends nothing; no request waits on it, and the next subscribe is checked.
        try {
            // Every channel topic of the organization is checked, since the space's channels are not looked up
            // here; the other channels' authorizers keep what the users may still read.
            int endedSubscriptions = realtimeSessionRegistry.revalidateSubscriptions(usersWhoMayHaveLostTheSpace,
                    RealtimeDestinationUtil.organizationTopic(event.organizationId(),
                            ChatConstant.CHAT_CHANNEL_TOPIC_SUFFIX_PREFIX));
            // Record how many subscriptions the change ended.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_SPACE_ACCESS_REVALIDATED,
                    event.spaceId(), endedSubscriptions);
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_SPACE_REVALIDATION_FAILED,
                    failure, event.spaceId(), usersWhoMayHaveLostTheSpace.size());
        }
    }

    /**
     * Sends a voice channel's full participant list as a VOICE_STATE to its readers: the organization topic
     * for a channel without a space, the user queue of each reader of its space otherwise. A deleted channel
     * sends nothing: its readers drop it on the channel's own signal.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     * @param event the committed change
     */
    @Async(RealtimeConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onVoiceChanged(ChatVoiceChangedEvent event) {
        Optional<ChatChannel> channel;
        boolean organizationWide;
        ChatVoiceStateSignal signal;
        Set<UUID> readers;
        try {
            channel = chatChannelRepository.findById(event.channelId());
            if (channel.isEmpty()) {
                return;
            }
            signal = ChatVoiceStateSignal.of(event.channelId(),
                    chatVoiceQueryService.listChannelParticipantIds(event.channelId()));
            // Every member reads a channel without a space, so its call goes to the organization topic.
            organizationWide = isOrganizationWide(channel);
            // Only the readers of a channel the organization does not read as a whole may see who is in its call.
            readers = findQueueReaders(channel, organizationWide);
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_VOICE_SIGNAL_PUBLISH_FAILED,
                    failure, event.channelId());
            return;
        }
        // The organization topic for a channel every member reads, the readers' own queues otherwise.
        publishToReaders(channel.get().getOrganizationId(), organizationWide, readers, signal,
                ChatConstant.SIGNAL_VOICE_STATE, event.channelId());
    }

    /**
     * Sends the reader's fresh unread counts to all of the reader's sessions
     * in the organization, so reading on one device clears the badge on the
     * others. When the position moved, it also goes to the channel's read
     * receipt topic as a READ_RECEIPT, so the open clients of the conversation
     * update its read receipts; a share mention cleared without a move
     * changes no receipt and sends none.
     *
     * @param event the committed read position
     */
    @Async(RealtimeConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReadStateChanged(ChatReadStateChangedEvent event) {
        if (event.lastReadAt() != null) {
            publishToTopic(RealtimeDestinationUtil.organizationTopic(event.organizationId(),
                            ChatConstant.CHAT_CHANNEL_TOPIC_SUFFIX_PREFIX + event.channelId()
                                    + ChatConstant.CHAT_CHANNEL_READ_RECEIPTS_TOPIC_SUFFIX),
                    event.organizationId(), ChatReadReceiptSignal.of(event), ChatConstant.SIGNAL_READ_RECEIPT,
                    event.lastReadMessageId());
        }
        pushUnreadTo(event.organizationId(), List.of(event.userId()), event.threadId(), event.lastReadMessageId());
    }

    /**
     * Publishes a member coming online or going offline in an organization as
     * a PRESENCE signal on that organization's chat topic, where the member
     * list and the mention suggestions read it.
     *
     * Unlike the handlers above it runs synchronously in the session
     * registry's callback, so the online and offline signals of one member
     * keep their order. A failure is not caught here: the registry logs it at
     * error and its presence state stays correct; clients read presence again
     * over REST on their next connect.
     *
     * @param event the first session opened or the last one closed
     */
    @EventListener
    public void onPresenceChanged(RealtimePresenceChangedEvent event) {
        realtimeSignalBus.publishToTopic(organizationChatTopic(event.organizationId()),
                ChatPresenceSignal.of(event.userId(), event.online()));
    }

    // -------------Fan-out-----------//

    /**
     * Builds the signal of a new or edited message. The version comes with
     * the neutral copy when there is one; without it, under the fallback rule
     * or after a failed build, only the version is read.
     */
    private ChatMessageSignal messageSignal(String type, ChatMessageChangedEvent event) {
        ChatMessageResponse message = neutralMessage(type, event);
        Instant version = message != null ? message.version() : messageVersion(type, event);
        return ChatMessageSignal.of(type, event, version, message);
    }

    /**
     * Reads the version of a message sent without its neutral copy; null when
     * it is gone or the read fails. A failure is logged and the signal still
     * goes out without the version, as without the copy.
     */
    private Instant messageVersion(String type, ChatMessageChangedEvent event) {
        try {
            return chatMessageQueryService.findMessageVersion(event.organizationId(), event.messageId())
                    .orElse(null);
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_SIGNAL_PAYLOAD_FAILED,
                    failure, type, event.organizationId(), event.messageId());
            return null;
        }
    }

    /**
     * Builds the reader-neutral copy of a new or edited message; null when
     * its copy would differ per reader, when it is gone, or when the build
     * fails. A failure is logged and the signal still goes out without the
     * copy, so clients read the message themselves instead of missing it; it
     * is not retried, since a retry would hold a fan-out thread that other
     * channels' signals wait for.
     */
    private ChatMessageResponse neutralMessage(String type, ChatMessageChangedEvent event) {
        try {
            return chatMessageQueryService.findNeutralMessage(event.organizationId(), event.messageId(),
                    event.clientNonce()).orElse(null);
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_SIGNAL_PAYLOAD_FAILED,
                    failure, type, event.organizationId(), event.messageId());
            return null;
        }
    }

    /**
     * Pushes unread counts to the online readers a conversation concerns:
     * every online reader of the channel for the channel itself (threadId
     * null), the online members of the thread who still read the channel
     * otherwise, except the excluded user.
     */
    private void pushUnread(UUID organizationId, UUID channelId, UUID threadId, UUID excludedUserId,
                            UUID sourceId) {
        Set<UUID> audience;
        try {
            audience = findOnlineReaders(organizationId, channelId);
            if (threadId != null) {
                Set<UUID> threadReaders =
                        new LinkedHashSet<>(chatThreadMemberRepository.findUserIdsByThreadId(threadId));
                threadReaders.retainAll(audience);
                audience = threadReaders;
            }
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_UNREAD_FANOUT_FAILED,
                    failure, organizationId, threadId, sourceId);
            return;
        }
        Set<UUID> recipients = new LinkedHashSet<>(audience);
        if (excludedUserId != null) {
            recipients.remove(excludedUserId);
        }
        pushUnreadTo(organizationId, recipients, threadId, sourceId);
    }

    /**
     * Pushes unread counts to those of the given users who are online in the
     * organization, reading all their counts in one query.
     */
    private void pushUnreadTo(UUID organizationId, Collection<UUID> userIds, UUID threadId, UUID sourceId) {
        Map<UUID, ChatUnreadResponse> unreadByUser;
        try {
            Set<UUID> online = realtimeSessionRegistry.onlineUserIds(organizationId);
            Set<UUID> recipients = new LinkedHashSet<>(userIds);
            recipients.retainAll(online);
            if (recipients.isEmpty()) {
                return;
            }
            unreadByUser = chatReadStateQueryService.getUnreadByUsers(organizationId, recipients);
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_UNREAD_FANOUT_FAILED,
                    failure, organizationId, threadId, sourceId);
            return;
        }
        unreadByUser.forEach((userId, unread) -> publishToUser(userId, organizationId, ChatUnreadSignal.of(unread),
                ChatConstant.SIGNAL_UNREAD_CHANGED, sourceId));
    }

    /**
     * The online users who can read a channel: everyone online for a channel
     * without a space, the online readers of a space channel, the online
     * members of a direct message or group chat, nobody for a channel that is gone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     */
    private Set<UUID> findOnlineReaders(UUID organizationId, UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_ONLINE_READERS_FINDING,
                channelId);
        Optional<ChatChannel> channel = chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId);
        Set<UUID> online = realtimeSessionRegistry.onlineUserIds(organizationId);
        // Every member reads a live channel without a space that is not a direct conversation.
        boolean organizationWide = channel.isPresent() && channel.get().getSpaceId() == null
                && channel.get().getVisibility() != ChatChannelVisibility.DIRECT;
        Set<UUID> readers = new LinkedHashSet<>();
        // Everyone online reads a channel without a space.
        if (organizationWide) {
            readers.addAll(online);
        }
        // Any other live channel keeps its own readers who are online.
        if (channel.isPresent() && !organizationWide) {
            readers.addAll(chatChannelQueryService.findReaderIds(channel.get()));
            readers.retainAll(online);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_ONLINE_READERS_FOUND,
                channelId, readers.size());
        return readers;
    }

    /**
     * Finds the changed channel, a deleted one included, so a deletion still
     * reaches the readers of its space; a direct conversation is not read,
     * because its member rows name its audience.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Optional<ChatChannel> findChangedChannel(ChatChannelChangedEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_CHANGED_CHANNEL_FINDING,
                event.channelId(), event.visibility());
        Optional<ChatChannel> channel = Optional.empty();
        // Any channel but a direct conversation is read, its deleted row included.
        if (event.visibility() != ChatChannelVisibility.DIRECT) {
            channel = chatChannelRepository.findByIdWithDeleted(event.channelId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_CHANGED_CHANNEL_FOUND,
                event.channelId(), channel.isPresent());
        return channel;
    }

    /**
     * The users told of a channel change in their own queues: the members of
     * a direct message or group chat, or the readers of a channel the
     * organization does not read as a whole, each plus the users the change
     * added or removed. A channel every member reads, whose change goes to
     * the organization topic, and a channel that could not be found are told
     * to nobody, so a change never reaches someone who does not read it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> findChannelChangeRecipients(ChatChannelChangedEvent event, Optional<ChatChannel> channel,
                                                  boolean organizationWide) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER,
                ChatListenerLogConstant.CHAT_CHANNEL_CHANGE_RECIPIENTS_FINDING, event.channelId(), event.type());
        Set<UUID> recipients = new LinkedHashSet<>();
        // A direct message or group chat: its member list.
        if (event.visibility() == ChatChannelVisibility.DIRECT) {
            recipients.addAll(chatChannelMemberRepository.findUserIdsByChannelId(event.channelId()));
            recipients.addAll(event.affectedUserIds());
        }
        // Any other channel the organization does not read as a whole: its readers.
        if (channel.isPresent() && !organizationWide) {
            recipients.addAll(chatChannelQueryService.findReaderIds(channel.get()));
            recipients.addAll(event.affectedUserIds());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER,
                ChatListenerLogConstant.CHAT_CHANNEL_CHANGE_RECIPIENTS_FOUND, event.channelId(), recipients.size());
        return recipients;
    }

    /**
     * The readers of a channel told in their own queues: those of a channel
     * the organization does not read as a whole, nobody for a channel every
     * member reads, which the organization topic reaches.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> findQueueReaders(Optional<ChatChannel> channel, boolean organizationWide) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_QUEUE_READERS_FINDING,
                channel.isPresent());
        Set<UUID> readers = Set.of();
        // Only a channel with readers of its own has anyone to tell in a queue.
        if (channel.isPresent() && !organizationWide) {
            readers = chatChannelQueryService.findReaderIds(channel.get());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_QUEUE_READERS_FOUND,
                readers.size());
        return readers;
    }

    /**
     * Tells whether every member of the organization reads the channel: a
     * live or deleted channel without a space that is not a direct
     * conversation. An unknown channel is not organization-wide, so nothing
     * about it goes to the organization topic.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private static boolean isOrganizationWide(Optional<ChatChannel> channel) {
        return channel.isPresent() && channel.get().getSpaceId() == null
                && channel.get().getVisibility() != ChatChannelVisibility.DIRECT;
    }

    /**
     * Publishes a channel's signal to its readers: the organization topic for
     * a channel every member reads, otherwise the own queue of each
     * recipient, so no one else learns of the channel.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private void publishToReaders(UUID organizationId, boolean organizationWide, Collection<UUID> recipients,
                                  RealtimeSignal signal, String type, UUID sourceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_READERS_SIGNAL_PUBLISHING,
                type, sourceId, organizationWide);
        // Every member reads a channel without a space, so the organization topic carries the signal.
        if (organizationWide) {
            try {
                realtimeSignalBus.publishToTopic(RealtimeDestinationUtil.organizationTopic(organizationId,
                        ChatConstant.CHAT_TOPIC_SUFFIX), signal);
            } catch (RuntimeException failure) {
                loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_SIGNAL_PUBLISH_FAILED,
                        failure, type, organizationId, sourceId);
            }
        } else {
            // Any other channel's signal goes to each recipient's own queue; one failed queue spares the others.
            for (UUID userId : recipients) {
                try {
                    realtimeSignalBus.publishToUser(userId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
                } catch (RuntimeException failure) {
                    loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                            ChatExceptionLogConstant.CHAT_USER_SIGNAL_PUBLISH_FAILED, failure, type, userId,
                            organizationId, sourceId);
                }
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_READERS_SIGNAL_PUBLISHED,
                type, sourceId, recipients.size());
    }

    /**
     * Checks again the subscriptions to the channel's topics of the users a
     * change may have cut off from the channel, so a removed reader stops
     * receiving them. Its message topic and read receipt topic both start
     * with the channel topic.
     */
    private void revalidate(ChatChannelChangedEvent event) {
        Collection<UUID> users = null;
        try {
            switch (event.type()) {
                case MEMBERS_REMOVED, MOVED -> users = event.affectedUserIds();
                case DELETED -> users = realtimeSessionRegistry.onlineUserIds(event.organizationId());
                default -> {
                    // Creations, renames and additions end nobody's right to read.
                }
            }
            if (users != null && !users.isEmpty()) {
                realtimeSessionRegistry.revalidateSubscriptions(users, RealtimeDestinationUtil.organizationTopic(
                        event.organizationId(), ChatConstant.CHAT_CHANNEL_TOPIC_SUFFIX_PREFIX + event.channelId()));
            }
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    ChatExceptionLogConstant.CHAT_CHANNEL_REVALIDATION_FAILED,
                    failure, event.organizationId(), event.channelId(), users);
        }
    }

    /**
     * The users told of a space change: the space's named readers, the users
     * the change concerns, and the owners and admins who are online, since
     * they see every space. A lookup that fails is logged and leaves nobody
     * to tell, so a half-known audience never hears of the space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> findSpaceChangeRecipients(ChatSpaceChangedEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_SPACE_CHANGE_RECIPIENTS_FINDING,
                event.spaceId(), event.type());
        Set<UUID> recipients = new LinkedHashSet<>();
        // A failed lookup tells nobody: no request waits on this signal, so the error log is where it surfaces.
        try {
            // The users named on the space read it.
            recipients.addAll(chatSpaceQueryService.findMemberIds(event.spaceId()));
            // The users the change named, who must reload their spaces too.
            recipients.addAll(event.affectedUserIds());
            // Owners and admins see every space, but only the online ones have a queue to reach.
            Set<UUID> ownersAndAdmins = new LinkedHashSet<>(chatSpaceAccessHelper.findOwnersAndAdmins(
                    event.organizationId()));
            ownersAndAdmins.retainAll(realtimeSessionRegistry.onlineUserIds(event.organizationId()));
            recipients.addAll(ownersAndAdmins);
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_SPACE_SIGNAL_PUBLISH_FAILED,
                    failure, event.type(), event.spaceId());
            recipients.clear();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_SPACE_CHANGE_RECIPIENTS_FOUND,
                event.spaceId(), recipients.size());
        return recipients;
    }

    /**
     * The users a space change may have cut off from the space's channels:
     * the users taken off its list by name, who lost it with an organization
     * group or who left an assigned group, nobody for any other change. A
     * change of a group's members names those who gained the space too;
     * their check finds nothing to end.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<UUID> selectUsersWhoMayHaveLostTheSpace(ChatSpaceChangedEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_SPACE_ACCESS_LOSERS_SELECTING,
                event.spaceId(), event.type());
        List<UUID> usersWhoMayHaveLostTheSpace = List.of();
        // Taking users off the list, or a group off the space, cuts off the users the change names; creations,
        // renames, deletions of an empty space and additions cut off nobody.
        if (event.type() == ChatSpaceChangedEvent.Type.MEMBERS_REMOVED
                || event.type() == ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_REMOVED) {
            usersWhoMayHaveLostTheSpace = event.affectedUserIds();
        }
        // A change of an assigned group's members names who gained and who lost the space.
        if (event.type() == ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_MEMBERS_CHANGED) {
            usersWhoMayHaveLostTheSpace = event.affectedUserIds();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, ChatListenerLogConstant.CHAT_SPACE_ACCESS_LOSERS_SELECTED,
                event.spaceId(), usersWhoMayHaveLostTheSpace.size());
        return usersWhoMayHaveLostTheSpace;
    }

    private void publishMembership(ChatThreadChangedEvent event, boolean member) {
        for (UUID userId : event.userIds()) {
            publishToUser(userId, event.organizationId(), ChatThreadMembershipSignal.of(event.threadId(), member),
                    ChatConstant.SIGNAL_THREAD_MEMBERSHIP_CHANGED, event.threadId());
        }
    }

    private static String organizationChatTopic(UUID organizationId) {
        return RealtimeDestinationUtil.organizationTopic(organizationId, ChatConstant.CHAT_TOPIC_SUFFIX);
    }

    private void publishToChannel(UUID organizationId, UUID channelId, RealtimeSignal signal, String type,
                                  UUID sourceId) {
        publishToTopic(RealtimeDestinationUtil.organizationTopic(organizationId,
                ChatConstant.CHAT_CHANNEL_TOPIC_SUFFIX_PREFIX + channelId), organizationId, signal, type, sourceId);
    }

    private void publishToTopic(String topic, UUID organizationId, RealtimeSignal signal, String type,
                                UUID sourceId) {
        try {
            realtimeSignalBus.publishToTopic(topic, signal);
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_SIGNAL_PUBLISH_FAILED,
                    failure, type, organizationId, sourceId);
        }
    }

    private void publishToUser(UUID userId, UUID organizationId, RealtimeSignal signal, String type, UUID sourceId) {
        try {
            realtimeSignalBus.publishToUser(userId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    ChatExceptionLogConstant.CHAT_USER_SIGNAL_PUBLISH_FAILED, failure, type, userId, organizationId,
                    sourceId);
        }
    }
}
