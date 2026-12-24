package com.korur.oba.apps.chat.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.text.BreakIterator;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.dto.request.ChatMessageQueryRequest;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.chat.entity.ChatThread;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.enums.ChatThreadStatus;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.chat.repository.ChatThreadRepository;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdate;
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.pullrequest.service.PullRequestShareQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.enums.ExceptionStateError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.ParsedMentions;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Validator for chat channels, messages, reactions, pins, threads, daily
 * update and pull request share entries and page cursors: lookups scoped to an organization,
 * authorship and role rules, channel field rules, and the limits the client
 * enforces too.
 *
 * Every refusal here answers a request the client got wrong or may not make,
 * an expected 4xx and no server fault, so it is logged at warn, never at
 * error, and error alerts keep pointing at real failures.
 *
 * Every lookup is scoped to the request's organization, and a row of another
 * organization is reported as not found, never as forbidden, so a message or
 * thread ID reveals nothing about other organizations. The request DTOs carry
 * the size limits as Bean Validation annotations as well; the checks here also
 * count what only the server can count, such as the tokens outside code, and
 * guard callers that build a request without the controller, such as the daily
 * update service.
 */
@Component
@RequiredArgsConstructor
public class ChatValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatValidator.class);

    private final ChatMessageRepository chatMessageRepository;
    private final ChatThreadRepository chatThreadRepository;
    private final DailyUpdateQueryService dailyUpdateQueryService;
    private final PullRequestShareQueryService pullRequestShareQueryService;
    private final LoggingService loggingService;

    /**
     * Ensures a live message exists in the organization and returns it.
     *
     * @param organizationId the request's organization
     * @param messageId      ID of the message
     * @return the message
     * @throws NotFoundException NOT_CHAT_MESSAGE_FOUND when the message is absent, deleted or of another organization
     */
    public ChatMessage ensureMessageExists(UUID organizationId, UUID messageId) {
        return chatMessageRepository.findByIdAndOrganizationId(messageId, organizationId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            ChatExceptionLogConstant.CHAT_MESSAGE_NOT_FOUND, messageId, organizationId);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_CHAT_MESSAGE_FOUND,
                            Map.of(ChatConstant.FIELD_MESSAGE_ID, messageId));
                });
    }

    /**
     * Ensures a thread exists in the organization and returns it.
     *
     * @param organizationId the request's organization
     * @param threadId       ID of the thread
     * @return the thread
     * @throws NotFoundException NOT_CHAT_THREAD_FOUND when the thread is absent or of another organization
     */
    public ChatThread ensureThreadExists(UUID organizationId, UUID threadId) {
        return chatThreadRepository.findByIdAndOrganizationId(threadId, organizationId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            ChatExceptionLogConstant.CHAT_THREAD_NOT_FOUND, threadId, organizationId);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_CHAT_THREAD_FOUND,
                            Map.of(ChatConstant.FIELD_THREAD_ID, threadId));
                });
    }

    /**
     * Ensures a thread belongs to the channel a request names, so a thread ID
     * never reaches into another channel.
     *
     * @param thread    the thread, from ensureThreadExists
     * @param channelId the channel of the request
     * @throws NotFoundException NOT_CHAT_THREAD_FOUND when the thread is in another channel
     */
    public void ensureThreadInChannel(ChatThread thread, UUID channelId) {
        if (!thread.getChannelId().equals(channelId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_THREAD_OUTSIDE_CHANNEL, thread.getId(), channelId);
            throw new NotFoundException(
                    ExceptionDomainKazanError.NOT_CHAT_THREAD_FOUND,
                    Map.of(ChatConstant.FIELD_THREAD_ID, thread.getId()));
        }
    }

    /**
     * Ensures a message stays within the send limits: text after trimming, at
     * least one file, or a daily update or pull request share the message
     * stands for; at most
     * MAX_CONTENT_LENGTH characters, tokens included; at most MAX_FILES files,
     * MAX_USER_MENTIONS distinct users and MAX_TICKET_REFS distinct entities.
     * Tokens inside code are not counted, because they are no mentions or
     * references.
     *
     * @param userId        the sender, for the log
     * @param content       message text, nullable
     * @param fileCount     number of files sent with the message; 0 for an edit
     * @param tokens        the tokens of content, from {@link com.korur.oba.shrine.mention.helper.MentionParser#parse}
     * @param dailyUpdateId daily update the message stands for, whose card is its content; null otherwise
     * @param pullRequestShareId pull request share the message stands for, whose card is its content; null otherwise
     * @throws ValidationException VAL_CHAT_MESSAGE_INVALID naming the first broken limit and its value
     */
    public void ensureWithinLimits(UUID userId, String content, int fileCount, ParsedMentions tokens,
                                   UUID dailyUpdateId, UUID pullRequestShareId) {
        if ((content == null || content.isBlank()) && fileCount == 0 && dailyUpdateId == null
                && pullRequestShareId == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_MESSAGE_EMPTY, userId);
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_CHAT_MESSAGE_INVALID,
                    Map.of(ChatConstant.FIELD_CONTENT, ChatConstant.MAX_CONTENT_LENGTH));
        }
        if (content != null && content.length() > ChatConstant.MAX_CONTENT_LENGTH) {
            throw limitExceeded(ChatConstant.FIELD_CONTENT, ChatConstant.MAX_CONTENT_LENGTH, content.length());
        }
        if (fileCount > ChatConstant.MAX_FILES) {
            throw limitExceeded(ChatConstant.FIELD_FILES, ChatConstant.MAX_FILES, fileCount);
        }
        if (tokens.userIds().size() > ChatConstant.MAX_USER_MENTIONS) {
            throw limitExceeded(ChatConstant.FIELD_MENTIONS, ChatConstant.MAX_USER_MENTIONS, tokens.userIds().size());
        }
        if (tokens.entities().size() > ChatConstant.MAX_TICKET_REFS) {
            throw limitExceeded(ChatConstant.FIELD_TICKET_REFS, ChatConstant.MAX_TICKET_REFS,
                    tokens.entities().size());
        }
    }

    /**
     * Ensures every mentioned user can read the conversation. The readers
     * are worked out by the caller with the app rule applied, so a user who
     * may not open the conversation's app is refused like any other user
     * who cannot read it.
     *
     * @param organizationId  the request's organization
     * @param mentionedIds    users mentioned directly
     * @param activeMemberIds IDs of the users who can read the conversation
     * @throws ValidationException VAL_CHAT_MENTION_NOT_MEMBER naming the first user who cannot read it
     */
    public void ensureMentionsAreMembers(UUID organizationId, Collection<UUID> mentionedIds,
                                         Collection<UUID> activeMemberIds) {
        Set<UUID> members = new HashSet<>(activeMemberIds);
        for (UUID mentionedId : mentionedIds) {
            if (!members.contains(mentionedId)) {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        ChatExceptionLogConstant.CHAT_MENTION_NOT_MEMBER, mentionedId, organizationId);
                throw new ValidationException(
                        ExceptionDomainKazanError.VAL_CHAT_MENTION_NOT_MEMBER,
                        Map.of(ChatConstant.FIELD_USER_ID, mentionedId));
            }
        }
    }

    /**
     * Ensures every referenced ticket was found among the tickets the author
     * can reach. The tickets come from
     * {@link com.korur.oba.apps.kazan.ticket.service.TicketQueryService#getAccessibleTickets},
     * which leaves out deleted tickets and tickets on boards the author is not
     * a member of; both are reported as not found, so a foreign ticket is not
     * revealed.
     *
     * @param requestedTicketIds tickets referenced by the message
     * @param foundTickets       tickets returned for those IDs
     * @throws NotFoundException NOT_TICKET_FOUND naming the first missing ticket
     */
    public void ensureTicketsAccessible(Collection<UUID> requestedTicketIds, Collection<Ticket> foundTickets) {
        Set<UUID> foundIds = new HashSet<>();
        for (Ticket ticket : foundTickets) {
            foundIds.add(ticket.getId());
        }
        List<UUID> missingIds = requestedTicketIds.stream()
                .filter(ticketId -> !foundIds.contains(ticketId))
                .toList();
        if (!missingIds.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_TICKET_REFS_NOT_ACCESSIBLE, missingIds);
            throw new NotFoundException(
                    ExceptionDomainKazanError.NOT_TICKET_FOUND,
                    Map.of(ChatConstant.FIELD_TICKET_ID, missingIds.getFirst()));
        }
    }

    /**
     * Ensures a reply quotes a message of the same conversation: the channel
     * for a channel message, the same thread for a thread message.
     *
     * @param target   the quoted message, from ensureMessageExists
     * @param threadId thread of the new message; null in the channel
     * @throws ValidationException VAL_CHAT_REPLY_OUTSIDE_CONVERSATION when the target is elsewhere
     */
    public void ensureReplyInConversation(ChatMessage target, UUID threadId) {
        UUID targetThreadId = target.getThread() == null ? null : target.getThread().getId();
        if (!Objects.equals(targetThreadId, threadId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_REPLY_OUTSIDE_CONVERSATION, target.getId(), threadId);
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_CHAT_REPLY_OUTSIDE_CONVERSATION,
                    Map.of(ChatConstant.FIELD_REPLY_TO_MESSAGE_ID, target.getId()));
        }
    }

    /**
     * Ensures the user wrote the message; only the author may edit it, also
     * against an owner or admin, so nobody puts words in another's name.
     *
     * @param message the message
     * @param user    the current user
     * @throws ForbiddenException SEC_CANNOT_MODIFY_OTHERS_MESSAGE when the user is not the author
     */
    public void ensureAuthor(ChatMessage message, User user) {
        if (!message.getAuthor().getId().equals(user.getId())) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_MESSAGE_NOT_AUTHOR, message.getId(), user.getId());
            throw new ForbiddenException(
                    ExceptionDomainKazanError.SEC_CANNOT_MODIFY_OTHERS_MESSAGE,
                    Map.of(ChatConstant.FIELD_MESSAGE_ID, message.getId()));
        }
    }

    /**
     * Ensures the user may delete the message: its author, or an owner or
     * admin of the organization, who moderate the channel.
     *
     * @param message the message
     * @param user    the current user
     * @param role    the user's role in the organization; null when the user is no member
     * @throws ForbiddenException SEC_CANNOT_DELETE_OTHERS_MESSAGE otherwise
     */
    public void ensureCanDelete(ChatMessage message, User user, OrganizationMemberRole role) {
        if (!message.getAuthor().getId().equals(user.getId()) && !isOwnerOrAdmin(role)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_DELETE_NOT_ALLOWED, message.getId(), user.getId(), role);
            throw new ForbiddenException(
                    ExceptionDomainKazanError.SEC_CANNOT_DELETE_OTHERS_MESSAGE,
                    Map.of(ChatConstant.FIELD_MESSAGE_ID, message.getId()));
        }
    }

    /**
     * Ensures the message is no daily update message, which changes only
     * through its daily update, so the update and its message never diverge.
     *
     * @param message the message
     * @throws ValidationException VAL_CHAT_DAILY_UPDATE_MESSAGE_READ_ONLY for a message with a daily update
     */
    public void ensureNotDailyUpdate(ChatMessage message) {
        if (message.getDailyUpdateId() != null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_DAILY_UPDATE_MESSAGE_READ_ONLY, message.getId());
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_CHAT_DAILY_UPDATE_MESSAGE_READ_ONLY,
                    Map.of(ChatConstant.FIELD_MESSAGE_ID, message.getId()));
        }
    }

    /**
     * Ensures the message is no pull request share entry, which changes only
     * through its share's own edit and delete, so the share and its card
     * never diverge. The error names the share, so a client can tell this
     * refusal from any other invalid edit.
     *
     * @param message the message
     * @throws ValidationException GEN_VAL_001 naming pullRequestShareId for a share entry
     */
    public void ensureNotPullRequestShare(ChatMessage message) {
        if (message.getPullRequestShareId() != null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_PULL_REQUEST_SHARE_MESSAGE_READ_ONLY, message.getId(),
                    message.getPullRequestShareId());
            throw new ValidationException(
                    ExceptionValidationError.VALIDATION,
                    Map.of(ChatConstant.FIELD_PULL_REQUEST_SHARE_ID, message.getPullRequestShareId()));
        }
    }

    /**
     * Ensures the user may pin or unpin the message: its author, or an owner
     * or admin of the organization.
     *
     * @param message the message
     * @param user    the current user
     * @param role    the user's role in the organization
     * @throws ForbiddenException SEC_CANNOT_PIN_MESSAGE otherwise
     */
    public void ensureCanPin(ChatMessage message, User user, OrganizationMemberRole role) {
        if (!message.getAuthor().getId().equals(user.getId()) && !isOwnerOrAdmin(role)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_PIN_NOT_ALLOWED, message.getId(), user.getId());
            throw new ForbiddenException(
                    ExceptionDomainKazanError.SEC_CANNOT_PIN_MESSAGE,
                    Map.of(ChatConstant.FIELD_MESSAGE_ID, message.getId()));
        }
    }

    /**
     * Ensures a channel, its threads included, has room for one more pin.
     *
     * @param channelId the channel of the message to pin
     * @throws ValidationException VAL_CHAT_PIN_LIMIT_REACHED when MAX_PINS live messages are pinned
     */
    public void ensurePinLimitNotReached(UUID channelId) {
        if (chatMessageRepository.countPinnedMessages(channelId) >= ChatConstant.MAX_PINS) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_PIN_LIMIT_REACHED, channelId, ChatConstant.MAX_PINS);
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_CHAT_PIN_LIMIT_REACHED,
                    Map.of(ChatConstant.FIELD_PINS, ChatConstant.MAX_PINS));
        }
    }

    /**
     * Ensures a page request names at most one of before, after and around.
     *
     * @param request the page request
     * @throws ValidationException VAL_CHAT_CURSOR_CONFLICT when two or more cursors are set
     */
    public void ensureSingleCursor(ChatMessageQueryRequest request) {
        int cursors = (request.getBefore() == null ? 0 : 1)
                + (request.getAfter() == null ? 0 : 1)
                + (request.getAround() == null ? 0 : 1);
        if (cursors > 1) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_CURSOR_CONFLICT,
                    request.getBefore(), request.getAfter(), request.getAround());
            Map<String, Object> cursorValues = new HashMap<>();
            cursorValues.put(ChatConstant.FIELD_CURSOR, cursors);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_CURSOR_CONFLICT, cursorValues);
        }
    }

    /**
     * Returns the page size a read of messages, pins or threads asks for: the
     * given limit, or the default when the request names none. Request
     * validation already rejects a limit outside the range, and the check
     * repeats here because the size and its probe row become the row count of
     * a query: a caller that skips request validation must get the same
     * rejection, never a negative or overflowing row count. Callers compute
     * with the returned value only.
     *
     * @param limit       the limit of the request, or null for the default
     * @param defaultSize the page size when the request names no limit
     * @return the validated page size
     * @throws ValidationException {@link ExceptionValidationError#VALIDATION} naming the largest allowed limit
     */
    public int ensurePageSize(Integer limit, int defaultSize) {
        if (limit == null) {
            return defaultSize;
        }
        if (limit < ChatConstant.MIN_PAGE_SIZE || limit > ChatConstant.MAX_PAGE_SIZE) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_PAGE_SIZE_OUT_OF_RANGE,
                    limit, ChatConstant.MIN_PAGE_SIZE, ChatConstant.MAX_PAGE_SIZE);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(ChatConstant.FIELD_LIMIT, ChatConstant.MAX_PAGE_SIZE));
        }
        return limit;
    }

    /**
     * Ensures an emoji is exactly one grapheme of at most MAX_EMOJI_LENGTH
     * UTF-16 units. One grapheme keeps a reaction to one symbol, also for
     * emoji built from several code points such as a family or a flag.
     *
     * @param messageId the message reacted to, for the log
     * @param emoji     the emoji
     * @throws ValidationException VAL_CHAT_REACTION_INVALID otherwise
     */
    public void ensureEmojiValid(UUID messageId, String emoji) {
        int length = emoji == null ? 0 : emoji.length();
        if (length == 0 || length > ChatConstant.MAX_EMOJI_LENGTH || countGraphemes(emoji) != 1) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_REACTION_INVALID_EMOJI, messageId, length);
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_CHAT_REACTION_INVALID,
                    Map.of(ChatConstant.FIELD_EMOJI, ChatConstant.MAX_EMOJI_LENGTH));
        }
    }

    /**
     * Ensures a new emoji fits on the message: a message holds at most
     * MAX_REACTIONS_PER_MESSAGE distinct emoji, and another reaction with an
     * emoji already present always fits.
     *
     * @param messageId     the message reacted to
     * @param emojiPresent  true when the message already has a reaction with this emoji
     * @param distinctEmoji number of distinct emoji on the message
     * @throws ValidationException VAL_CHAT_REACTION_INVALID when a new emoji would exceed the limit
     */
    public void ensureReactionLimitNotReached(UUID messageId, boolean emojiPresent, long distinctEmoji) {
        if (!emojiPresent && distinctEmoji >= ChatConstant.MAX_REACTIONS_PER_MESSAGE) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_REACTION_LIMIT_REACHED, messageId,
                    ChatConstant.MAX_REACTIONS_PER_MESSAGE);
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_CHAT_REACTION_INVALID,
                    Map.of(ChatConstant.FIELD_REACTIONS, ChatConstant.MAX_REACTIONS_PER_MESSAGE));
        }
    }

    /**
     * Ensures a message can host a thread: a channel message, so threads do
     * not nest. A deleted root is already refused by ensureMessageExists.
     *
     * @param root the root message
     * @throws ValidationException VAL_CHAT_THREAD_INVALID for a thread message
     */
    public void ensureThreadRoot(ChatMessage root) {
        if (root.getThread() != null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_THREAD_ROOT_INVALID, root.getId());
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_CHAT_THREAD_INVALID,
                    Map.of(ChatConstant.FIELD_ROOT_MESSAGE_ID, root.getId()));
        }
    }

    /**
     * Ensures the root message has no thread yet. The 409 body names the
     * existing thread, so the client opens it instead.
     *
     * @param rootMessageId the root message
     * @throws ConflictException STA_CHAT_THREAD_EXISTS with the existing thread's ID
     */
    public void ensureNoThreadOn(UUID rootMessageId) {
        chatThreadRepository.findByRootMessageId(rootMessageId).ifPresent(existing -> {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_THREAD_EXISTS, rootMessageId, existing.getId());
            throw new ConflictException(
                    ExceptionDomainKazanError.STA_CHAT_THREAD_EXISTS,
                    Map.of(ChatConstant.FIELD_THREAD_ID, existing.getId()));
        });
    }

    /**
     * Ensures an auto-archive window is one of AUTO_ARCHIVE_MINUTES_OPTIONS,
     * the set the database check allows.
     *
     * @param threadId the thread, for the log; null while creating
     * @param minutes  the window
     * @throws ValidationException VAL_CHAT_THREAD_INVALID otherwise
     */
    public void ensureAutoArchiveMinutesValid(UUID threadId, Integer minutes) {
        if (minutes == null || !ChatConstant.AUTO_ARCHIVE_MINUTES_OPTIONS.contains(minutes)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_THREAD_AUTO_ARCHIVE_INVALID, threadId, minutes);
            Map<String, Object> values = new HashMap<>();
            values.put(ChatConstant.FIELD_AUTO_ARCHIVE_MINUTES, minutes);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_THREAD_INVALID, values);
        }
    }

    /**
     * Ensures a thread accepts replies and edits: a CLOSED thread is
     * read-only until it is reopened. Deleting, reacting and pinning stay
     * allowed and do not call this.
     *
     * @param thread the thread
     * @throws ConflictException STA_CHAT_THREAD_CLOSED when the thread is closed
     */
    public void ensureThreadOpen(ChatThread thread) {
        if (thread.getStatus() == ChatThreadStatus.CLOSED) {
            throw threadClosed(thread.getId());
        }
    }

    /**
     * Ensures a reply was recorded on its thread. The counter update finds no
     * row when the thread was closed after ensureThreadOpen passed, and the
     * reply must then fail like one sent after the close.
     *
     * @param threadId    the thread
     * @param updatedRows rows changed by {@link com.korur.oba.apps.chat.repository.ChatThreadRepository#incrementMessageCount}
     * @throws ConflictException STA_CHAT_THREAD_CLOSED when no row was changed
     */
    public void ensureReplyRecorded(UUID threadId, int updatedRows) {
        if (updatedRows == 0) {
            throw threadClosed(threadId);
        }
    }

    /**
     * Ensures the user may rename the thread, change its auto-archive
     * window and change its status: its creator, or an owner or admin of the organization.
     *
     * @param thread the thread
     * @param user   the current user
     * @param role   the user's role in the organization
     * @throws ForbiddenException SEC_CANNOT_MANAGE_THREAD otherwise
     */
    public void ensureCanManageThread(ChatThread thread, User user, OrganizationMemberRole role) {
        if (!canManageThread(thread, user.getId(), role)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_THREAD_MANAGE_NOT_ALLOWED, thread.getId(), user.getId());
            throw new ForbiddenException(
                    ExceptionDomainKazanError.SEC_CANNOT_MANAGE_THREAD,
                    Map.of(ChatConstant.FIELD_THREAD_ID, thread.getId()));
        }
    }

    /**
     * Tells whether a user may manage a thread, for the canManage flag of a
     * thread response and for ensureCanManageThread.
     *
     * @param thread the thread
     * @param userId the user
     * @param role   the user's role in the organization; null when the user is no member
     * @return true for the creator and for owners and admins
     */
    public boolean canManageThread(ChatThread thread, UUID userId, OrganizationMemberRole role) {
        return thread.getCreatedBy().equals(userId) || isOwnerOrAdmin(role);
    }

    /**
     * Refuses a change to a system message of a group chat: an edit, a
     * deletion, a reaction, a pin, a reply to it or a thread on it. The server
     * alone writes it, as the record of a change to the group.
     *
     * @param message the message acted on
     * @throws ValidationException VAL_CHAT_SYSTEM_MESSAGE_READ_ONLY for a system message
     */
    public void ensureNotSystemMessage(ChatMessage message) {
        if (message.getSystemEvent() != null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_SYSTEM_MESSAGE_READ_ONLY, message.getId());
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SYSTEM_MESSAGE_READ_ONLY,
                    Map.of(ChatConstant.FIELD_MESSAGE_ID, message.getId()));
        }
    }

    /**
     * Refuses an operation that direct messages and group chats do not have:
     * the channel endpoints (create, change, delete), threads, and a
     * channel asking to become one. They are managed only through their own
     * endpoints.
     *
     * @param visibility the visibility of the channel, or the one a request asks for
     * @param channelId  the channel; null while creating
     * @throws ValidationException VAL_CHAT_DIRECT_NOT_ALLOWED for {@link ChatChannelVisibility#DIRECT}
     */
    public void ensureNotDirect(ChatChannelVisibility visibility, UUID channelId) {
        if (visibility == ChatChannelVisibility.DIRECT) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_DIRECT_NOT_ALLOWED, channelId);
            Map<String, Object> values = new HashMap<>();
            values.put(ChatConstant.FIELD_CHANNEL_ID, channelId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_DIRECT_NOT_ALLOWED, values);
        }
    }

    /**
     * Ensures a voice channel keeps the {@link ChatChannelPurpose#GENERAL}
     * purpose: every other purpose posts messages into its channel, and a
     * voice channel holds none. The database check chat_channels_purpose_ck
     * holds the same rule.
     *
     * @param channelId the channel; null while creating
     * @param type      the type of the channel, or the one a create request asks for
     * @param purpose   the purpose the request asks for
     * @throws ValidationException VAL_CHAT_VOICE_PURPOSE for a voice channel with such a purpose
     */
    public void ensureVoiceChannelGeneral(UUID channelId, ChatChannelType type, ChatChannelPurpose purpose) {
        if (type == ChatChannelType.VOICE && purpose != ChatChannelPurpose.GENERAL) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_VOICE_CHANNEL_PURPOSE, purpose, channelId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_VOICE_PURPOSE);
        }
    }

    /**
     * Ensures a space a channel request names can hold the channel: only a
     * {@link ChatChannelPurpose#GENERAL} channel goes into a space, because
     * purpose channels are read by every member, and the space must be live
     * and of the channel's organization. A request that names no space
     * passes. The database check chat_channels_space_ck holds the first rule.
     *
     * @param organizationId     the organization of the channel
     * @param purpose            the purpose the request asks for
     * @param spaceId            the space the request names; null when it names none
     * @param spaceOfOrganization true when the named space is live and of the organization
     * @throws ValidationException VAL_CHAT_CHANNEL_SPACE_MISMATCH for a space the channel cannot go into
     */
    public void ensureChannelSpace(UUID organizationId, ChatChannelPurpose purpose, UUID spaceId,
                                   boolean spaceOfOrganization) {
        if (spaceId == null) {
            return;
        }
        if (purpose != ChatChannelPurpose.GENERAL || !spaceOfOrganization) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_CHANNEL_SPACE_MISMATCH, purpose, spaceId, organizationId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH);
        }
    }

    /**
     * Ensures an update keeps a channel on its side of the space line: a
     * {@link ChatChannelPurpose#GENERAL} channel is read through its space and
     * a purpose channel by every member, so a change between the two would
     * silently widen or narrow who reads the channel. A change between two
     * purposes other than GENERAL passes.
     *
     * @param channelId        the channel
     * @param currentPurpose   the purpose the channel has
     * @param requestedPurpose the purpose the request asks for
     * @throws ValidationException VAL_CHAT_CHANNEL_SPACE_MISMATCH for a change into or out of GENERAL
     */
    public void ensurePurposeChangeKeepsSpace(UUID channelId, ChatChannelPurpose currentPurpose,
                                              ChatChannelPurpose requestedPurpose) {
        boolean generalBefore = currentPurpose == ChatChannelPurpose.GENERAL;
        boolean generalAfter = requestedPurpose == ChatChannelPurpose.GENERAL;
        if (generalBefore != generalAfter) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_CHANNEL_PURPOSE_SPACE_MISMATCH, currentPurpose, requestedPurpose,
                    channelId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH);
        }
    }

    /**
     * Ensures a channel is a text channel before a message, thread, reaction,
     * pin or typing signal goes into it: a voice channel is a place to talk
     * and holds no messages.
     *
     * @param channel the channel, from
     *                {@link com.korur.oba.apps.chat.service.ChatChannelQueryService#verifyChannelAccess}
     * @throws ValidationException VAL_CHAT_CHANNEL_NOT_TEXT for a channel of another type
     */
    public void ensureTextChannel(ChatChannel channel) {
        if (channel.getType() != ChatChannelType.TEXT) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_CHANNEL_NOT_TEXT, channel.getType(), channel.getId());
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_TEXT);
        }
    }

    /**
     * Ensures a channel is a voice channel before anyone joins it: only a
     * voice channel has a room to talk in.
     *
     * @param channel the channel, from
     *                {@link com.korur.oba.apps.chat.service.ChatChannelQueryService#verifyChannelAccess}
     * @throws ValidationException VAL_CHAT_CHANNEL_NOT_VOICE for a channel of another type
     */
    public void ensureVoiceChannel(ChatChannel channel) {
        if (channel.getType() != ChatChannelType.VOICE) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_CHANNEL_NOT_VOICE, channel.getType(), channel.getId());
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_VOICE);
        }
    }

    /**
     * Ensures the LiveKit media server is configured before a voice token is
     * signed, so the caller learns that voice is off instead of getting a
     * token no server accepts.
     *
     * @param channelId  the channel asked for, for the log line
     * @param properties the LiveKit integration's settings
     * @throws ServiceUnavailableException UPS_VOICE_UNAVAILABLE while the integration is off
     */
    public void ensureVoiceConfigured(UUID channelId, LiveKitProperties properties) {
        if (!properties.isConfigured()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_VOICE_NOT_CONFIGURED, channelId);
            throw new ServiceUnavailableException(ExceptionDomainKazanError.UPS_VOICE_UNAVAILABLE);
        }
    }

    /**
     * Ensures a channel asking for a purpose other than
     * {@link ChatChannelPurpose#GENERAL} does not take it from another
     * channel: only one live channel of an organization holds such a
     * purpose, and an admin gives it up explicitly by deleting that channel
     * first, so posts and readers never move to a channel by
     * surprise. The channel that already holds the purpose may keep it.
     *
     * @param organizationId the request's organization, for the log
     * @param channelId      the channel; null while creating
     * @param purpose        the purpose the request asks for
     * @param holderId       the live channel holding the purpose; null when none does
     * @throws ConflictException STA_CHAT_PURPOSE_TAKEN when another channel holds the purpose
     */
    public void ensurePurposeFree(UUID organizationId, UUID channelId, ChatChannelPurpose purpose, UUID holderId) {
        if (holderId != null && !holderId.equals(channelId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_CHANNEL_PURPOSE_TAKEN, purpose, channelId, holderId, organizationId);
            throw new ConflictException(
                    ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN,
                    Map.of(ChatConstant.FIELD_PURPOSE, purpose.name()));
        }
    }

    /**
     * Ensures a user sees a space before its members are listed: a space
     * the user neither reads nor sees as an owner or admin is reported like
     * a missing one, so its existence is not revealed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId the space
     * @param userId  the user
     * @param sees    true when the user reads the space or owns or administers the organization
     * @throws NotFoundException NOT_CHAT_SPACE_FOUND when the user does not see the space
     */
    public void ensureSpaceSeen(UUID spaceId, UUID userId, boolean sees) {
        // A space the user does not see answers exactly like a missing one.
        if (!sees) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_NOT_READ,
                    spaceId, userId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND);
        }
    }

    /**
     * Ensures every user named on a space is an ACTIVE member of its
     * organization, so a space never names someone who left or has not joined.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the space's organization, for the log
     * @param userIds        the users to name on the space
     * @param statuses       the membership status of each user who has a membership
     * @throws ValidationException VAL_CHAT_SPACE_MEMBER_INVALID for the first user who is no active member
     */
    public void ensureSpaceMembersActive(UUID organizationId, Collection<UUID> userIds,
                                         Map<UUID, OrganizationMemberStatus> statuses) {
        // Every user to name is checked, in the order asked.
        for (UUID userId : userIds) {
            // A user without a membership, or with one that is not ACTIVE, is refused.
            if (statuses.get(userId) != OrganizationMemberStatus.ACTIVE) {
                loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                        ChatExceptionLogConstant.CHAT_SPACE_MEMBER_NOT_ACTIVE, userId, organizationId);
                throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID);
            }
        }
    }

    /**
     * Ensures an organization stays within its space limit before it gets another space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization
     * @param liveSpaces     the number of live spaces it has now
     * @throws ValidationException VAL_CHAT_SPACE_LIMIT_REACHED when it already has the most allowed
     */
    public void ensureSpaceLimitNotReached(UUID organizationId, int liveSpaces) {
        // An organization at the limit gets no further space.
        if (liveSpaces >= ChatConstant.MAX_SPACES_PER_ORGANIZATION) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_LIMIT_REACHED,
                    organizationId, liveSpaces);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_LIMIT_REACHED);
        }
    }

    /**
     * Ensures a space holds no live channel before it is deleted: its
     * channels would stay readable only by owners and admins.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId       the space
     * @param holdsChannels true when a live channel is in the space
     * @throws ConflictException STA_CHAT_SPACE_NOT_EMPTY while the space holds a channel
     */
    public void ensureSpaceEmpty(UUID spaceId, boolean holdsChannels) {
        // A space that still holds a live channel is kept.
        if (holdsChannels) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_NOT_EMPTY,
                    spaceId);
            throw new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_NOT_EMPTY);
        }
    }

    /**
     * Ensures a user may take someone off a space's list: owners and admins
     * remove anyone, every other member only themselves, which is leaving.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId      the space
     * @param callerId     the caller
     * @param ownerOrAdmin true when the caller owns or administers the organization
     * @param userId       the user to take off the list
     * @throws ForbiddenException SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED when a member or guest removes someone else
     */
    public void ensureCanRemoveSpaceMember(UUID spaceId, UUID callerId, boolean ownerOrAdmin, UUID userId) {
        // An owner or admin decides who reads the space.
        if (ownerOrAdmin) {
            return;
        }
        // Anyone else may only take themselves off the list.
        if (!callerId.equals(userId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_SPACE_MEMBER_REMOVE_REFUSED, spaceId, userId);
            throw new ForbiddenException(ExceptionDomainKazanError.SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED);
        }
    }

    /**
     * Ensures every group to assign to a space is a live group of the space's
     * organization, so a space never reaches people through a group that is
     * missing, deleted or of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId  the space's organization, for the log
     * @param requestedGroups the groups to assign
     * @param liveGroups      the live groups of the organization among them
     * @throws NotFoundException NOT_GROUP_FOUND for the first group that is not one of them
     */
    public void ensureSpaceOrganizationGroupsLive(UUID organizationId, Collection<UUID> requestedGroups,
                                                  Collection<UUID> liveGroups) {
        // Every group to assign is checked, in the order asked.
        for (UUID groupId : requestedGroups) {
            // A group that is not a live group of the organization is refused.
            if (!liveGroups.contains(groupId)) {
                loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                        ChatExceptionLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_NOT_FOUND, groupId, organizationId);
                throw new NotFoundException(ExceptionDomainAccessError.NOT_GROUP_FOUND);
            }
        }
    }

    /**
     * Ensures a space stays within its organization group limit once groups
     * are assigned to it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId    the space
     * @param liveGroups the number of live groups assigned to it, the new ones included
     * @throws ValidationException VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED above the most allowed
     */
    public void ensureSpaceOrganizationGroupLimitNotExceeded(UUID spaceId, int liveGroups) {
        // A space above the limit after the assignment is refused, which rolls the assignment back.
        if (liveGroups > ChatConstant.MAX_ORGANIZATION_GROUPS_PER_SPACE) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED, spaceId, liveGroups);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED);
        }
    }

    /**
     * Ensures a group taken off a space was assigned to it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId the space
     * @param groupId the organization group
     * @param removed how many assignments of the group were taken off the space
     * @throws NotFoundException NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND when none was
     */
    public void ensureSpaceOrganizationGroupAssigned(UUID spaceId, UUID groupId, int removed) {
        // Taking off nothing means the group was never assigned to the space.
        if (removed == 0) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_NOT_ASSIGNED, spaceId, groupId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND);
        }
    }

    /**
     * Ensures a space has room for one more group (section), so its channel
     * column stays short enough to scan.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param spaceId    the space
     * @param liveGroups the number of live groups the space has now
     * @throws ValidationException VAL_CHAT_SPACE_GROUP_LIMIT_REACHED when the space has 50 groups already
     */
    public void ensureSpaceGroupLimitNotReached(UUID spaceId, long liveGroups) {
        // A space at the limit takes no further group.
        if (liveGroups >= ChatConstant.MAX_GROUPS_PER_SPACE) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_GROUP_LIMIT_REACHED,
                    spaceId, liveGroups);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_GROUP_LIMIT_REACHED);
        }
    }

    /**
     * Ensures an order names exactly the live items it arranges, each once.
     * An order built from an old list would drop an item another admin added,
     * or bring back one that was removed, so it is refused and reloaded.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param scopeId      the space or organization the order belongs to
     * @param liveItems    the live items
     * @param orderedItems the items the order names, in order
     * @throws ConflictException STA_CHAT_SPACE_LAYOUT_STALE when the two differ or an item repeats
     */
    public void ensureLayoutCurrent(UUID scopeId, Collection<UUID> liveItems, List<UUID> orderedItems) {
        Set<UUID> namedItems = new HashSet<>(orderedItems);
        // An order that names an item twice would give it two places.
        if (namedItems.size() != orderedItems.size()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_LAYOUT_STALE,
                    scopeId, liveItems.size(), orderedItems.size());
            throw new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE);
        }
        // An order that misses a live item, or names one that is gone, was built from an old list.
        if (!namedItems.equals(new HashSet<>(liveItems))) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_LAYOUT_STALE,
                    scopeId, liveItems.size(), orderedItems.size());
            throw new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE);
        }
    }

    /**
     * Ensures a message may stand for a daily update: the update is live and
     * belongs to the request's organization, the sender wrote it, the channel
     * is the daily updates channel, and the update has no chat entry yet, a
     * deleted one included. An update of another organization is reported as
     * not found, so its ID reveals nothing there. The unique key on
     * daily_update_id is the final guard against two entries posted at once.
     *
     * @param user           the sender
     * @param organizationId the request's organization
     * @param channel        the channel posted to, from
     *                       {@link com.korur.oba.apps.chat.service.ChatChannelQueryService#verifyChannelAccess}
     * @param dailyUpdateId  the daily update
     * @throws NotFoundException   NOT_DAILY_UPDATE_FOUND when the update is absent, deleted or of another
     *                             organization
     * @throws ForbiddenException  SEC_CANNOT_POST_OTHERS_UPDATE when the sender is not its author
     * @throws ValidationException VAL_CHAT_DAILY_UPDATE_CHANNEL when the channel is not the daily updates channel
     * @throws ConflictException   STA_CHAT_DAILY_UPDATE_POSTED when the update already has an entry
     */
    public void ensureDailyUpdateEntry(User user, UUID organizationId, ChatChannel channel, UUID dailyUpdateId) {
        DailyUpdate dailyUpdate = dailyUpdateQueryService.findDailyUpdate(dailyUpdateId)
                .filter(found -> organizationId.equals(found.getOrganizationId()))
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            ChatExceptionLogConstant.CHAT_DAILY_UPDATE_NOT_FOUND, dailyUpdateId, organizationId);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_DAILY_UPDATE_FOUND,
                            Map.of(ChatConstant.FIELD_DAILY_UPDATE_ID, dailyUpdateId));
                });
        if (!user.getId().equals(dailyUpdate.getAuthor().getId())) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_DAILY_UPDATE_NOT_AUTHOR, dailyUpdateId, user.getId());
            throw new ForbiddenException(
                    ExceptionDomainKazanError.SEC_CANNOT_POST_OTHERS_UPDATE,
                    Map.of(ChatConstant.FIELD_DAILY_UPDATE_ID, dailyUpdateId));
        }
        if (channel.getPurpose() != ChatChannelPurpose.DAILY_UPDATES) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_DAILY_UPDATE_CHANNEL_INVALID, dailyUpdateId, channel.getId(),
                    organizationId);
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_CHAT_DAILY_UPDATE_CHANNEL,
                    Map.of(ChatConstant.FIELD_CHANNEL_ID, channel.getId()));
        }
        if (chatMessageRepository.existsByDailyUpdateIdWithDeleted(dailyUpdateId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_DAILY_UPDATE_ALREADY_POSTED, dailyUpdateId);
            throw new ConflictException(
                    ExceptionDomainKazanError.STA_CHAT_DAILY_UPDATE_POSTED,
                    Map.of(ChatConstant.FIELD_DAILY_UPDATE_ID, dailyUpdateId));
        }
    }

    /**
     * Ensures a message may stand for a pull request share: the share is live
     * and belongs to the request's organization, the sender wrote it, the
     * channel is the pull requests channel, and the share has no chat entry
     * yet, a deleted one included. A share of another organization is
     * reported as not found, so its ID reveals nothing there. The unique key
     * on pull_request_share_id is the final guard against two entries posted
     * at once.
     *
     * @param user               the sender
     * @param organizationId     the request's organization
     * @param channel            the channel posted to, from
     *                           {@link com.korur.oba.apps.chat.service.ChatChannelQueryService#verifyChannelAccess}
     * @param pullRequestShareId the pull request share
     * @return the share, whose reviewers become the entry's mentions
     * @throws NotFoundException   NOT_PULL_REQUEST_SHARE_FOUND when the share is absent, deleted or of another
     *                             organization
     * @throws ForbiddenException  SEC_CANNOT_EDIT_OTHERS_SHARE when the sender is not its author
     * @throws ValidationException GEN_VAL_001 naming the channel when it is not the pull requests channel
     * @throws ConflictException   GEN_STA_004 when the share already has an entry
     */
    public PullRequestShare ensurePullRequestShareEntry(User user, UUID organizationId, ChatChannel channel,
                                                        UUID pullRequestShareId) {
        PullRequestShare share = pullRequestShareQueryService.findShare(organizationId, pullRequestShareId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            ChatExceptionLogConstant.CHAT_PULL_REQUEST_SHARE_NOT_FOUND, pullRequestShareId,
                            organizationId);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_PULL_REQUEST_SHARE_FOUND,
                            Map.of(ChatConstant.FIELD_PULL_REQUEST_SHARE_ID, pullRequestShareId));
                });
        if (!user.getId().equals(share.getAuthor().getId())) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_PULL_REQUEST_SHARE_NOT_AUTHOR, pullRequestShareId, user.getId());
            throw new ForbiddenException(
                    ExceptionDomainKazanError.SEC_CANNOT_EDIT_OTHERS_SHARE,
                    Map.of(ChatConstant.FIELD_PULL_REQUEST_SHARE_ID, pullRequestShareId));
        }
        if (channel.getPurpose() != ChatChannelPurpose.PULL_REQUESTS) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_PULL_REQUEST_SHARE_CHANNEL_INVALID, pullRequestShareId,
                    channel.getId(), organizationId);
            throw new ValidationException(
                    ExceptionValidationError.VALIDATION,
                    Map.of(ChatConstant.FIELD_CHANNEL_ID, channel.getId()));
        }
        if (chatMessageRepository.existsByPullRequestShareIdWithDeleted(pullRequestShareId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_PULL_REQUEST_SHARE_ALREADY_POSTED, pullRequestShareId);
            throw new ConflictException(
                    ExceptionStateError.DUPLICATE_ENTITY,
                    Map.of(ChatConstant.FIELD_PULL_REQUEST_SHARE_ID, pullRequestShareId));
        }
        return share;
    }

    /**
     * Ensures a pull request share entry stands alone: no thread, no files and
     * no daily update. The entry is a card of the pull requests channel
     * itself, and the schema allows it neither in a thread nor beside a daily
     * update.
     *
     * @param pullRequestShareId the pull request share
     * @param threadId           the thread posted to; null for the channel
     * @param fileCount          number of files sent with the entry
     * @param dailyUpdateId      the daily update sent with the entry; null for none
     * @throws ValidationException GEN_VAL_001 naming the first field the entry may not carry
     */
    public void ensurePullRequestShareAlone(UUID pullRequestShareId, UUID threadId, int fileCount,
                                            UUID dailyUpdateId) {
        String field = null;
        Object value = null;
        if (threadId != null) {
            field = ChatConstant.FIELD_THREAD_ID;
            value = threadId;
        } else if (fileCount > 0) {
            field = ChatConstant.FIELD_FILES;
            value = fileCount;
        } else if (dailyUpdateId != null) {
            field = ChatConstant.FIELD_DAILY_UPDATE_ID;
            value = dailyUpdateId;
        }
        if (field == null) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_PULL_REQUEST_SHARE_NOT_ALONE,
                field, pullRequestShareId);
        throw new ValidationException(ExceptionValidationError.VALIDATION, Map.of(field, value));
    }

    /**
     * Logs and builds the error of a reply or edit in a closed thread.
     */
    private ConflictException threadClosed(UUID threadId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_THREAD_CLOSED, threadId);
        return new ConflictException(
                ExceptionDomainKazanError.STA_CHAT_THREAD_CLOSED,
                Map.of(ChatConstant.FIELD_THREAD_ID, threadId));
    }

    /**
     * Logs and builds the error of a broken message limit.
     */
    private ValidationException limitExceeded(String field, int limit, int actual) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                ChatExceptionLogConstant.CHAT_MESSAGE_LIMIT_EXCEEDED, field, limit, actual);
        return new ValidationException(
                ExceptionDomainKazanError.VAL_CHAT_MESSAGE_INVALID,
                Map.of(field, limit));
    }

    private static boolean isOwnerOrAdmin(OrganizationMemberRole role) {
        return role == OrganizationMemberRole.OWNER || role == OrganizationMemberRole.ADMIN;
    }

    private static int countGraphemes(String text) {
        BreakIterator iterator = BreakIterator.getCharacterInstance();
        iterator.setText(text);
        int count = 0;
        while (iterator.next() != BreakIterator.DONE) {
            count++;
        }
        return count;
    }
}
