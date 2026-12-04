package com.korur.oba.apps.kazan.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatDirectConversationResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Read operations for direct messages and group chats: the inbox and one
 * conversation, only ever for a member of it.
 */
public interface ChatDirectQueryService {

    /**
     * Lists the reader's direct messages and group chats, most recent activity
     * first, each with its members and newest message. Unread counts come
     * with the other channels' from GET /kazan/chat/unread.
     *
     * @param user           the reader
     * @param organizationId the request's organization
     * @return the conversations, at most MAX_DIRECT_CONVERSATIONS
     */
    List<ChatDirectConversationResponse> listConversations(User user, UUID organizationId);

    /**
     * Reads one conversation the reader is a member of.
     *
     * @param user           the reader
     * @param organizationId the request's organization
     * @param channelId      the conversation
     * @return the conversation
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAZ_NOT_015 when it is no
     *         direct conversation of the reader
     */
    ChatDirectConversationResponse getConversation(User user, UUID organizationId, UUID channelId);

    /**
     * Finds a direct conversation the user is a member of, as the access
     * check of every direct message endpoint. A channel that is no direct
     * conversation, or one the user is not in, is reported as not found.
     *
     * @param organizationId the organization
     * @param userId         the member
     * @param channelId      the conversation
     * @return the conversation
     */
    ChatChannel requireConversation(UUID organizationId, UUID userId, UUID channelId);
}
