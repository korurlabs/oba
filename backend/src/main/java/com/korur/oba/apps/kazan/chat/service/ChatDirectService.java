package com.korur.oba.apps.kazan.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.kazan.chat.dto.request.ChatDirectOpenRequest;
import com.korur.oba.apps.kazan.chat.dto.request.ChatGroupCreateRequest;
import com.korur.oba.apps.kazan.chat.dto.request.ChatGroupUpdateRequest;
import com.korur.oba.apps.kazan.chat.dto.response.ChatDirectConversationResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write operations for direct messages and group chats.
 *
 * A direct message is between two people, one per pair and organization, or
 * between an agent and a person: an agent opens one in its own name from
 * {@link com.korur.oba.apps.kazan.ticket.listener.AgentTicketNoticeListener}
 * to tell that person about its ticket. A group chat holds 3 to 32 people; its
 * creator owns it, and only the owner adds, removes, renames and deletes. Any
 * member may leave; an owner who leaves hands the group to the longest-standing
 * member, and the last member to leave deletes it. Everyone the caller puts in
 * either must be an active person of the organization (no agent, no guest) who
 * may open Kazan. Each change of a group is recorded as a system message in it.
 */
public interface ChatDirectService {

    /**
     * Opens the direct message with another person, creating it the first time.
     *
     * Only the other person is checked here: an active person of the organization, not a guest, who may open
     * Kazan. The caller is checked before: a person by
     * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} on the request, and an agent,
     * which opens a direct message in its own name from
     * {@link com.korur.oba.apps.kazan.ticket.listener.AgentTicketNoticeListener} to tell a person about its
     * ticket, by that listener. The other person must meet the same rule for an agent as for a person, so an
     * agent never writes to another agent, a guest or someone without Kazan.
     *
     * @param user           the caller, a person or an agent
     * @param organizationId the request's organization
     * @param request        the other person
     * @return the conversation
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException when the other person is the
     *         caller, or is not an active, non-guest person of the organization who may open Kazan
     */
    ChatDirectConversationResponse openDirect(User user, UUID organizationId, ChatDirectOpenRequest request);

    /**
     * Creates a group chat the caller owns.
     *
     * @param user           the caller, its owner
     * @param organizationId the request's organization
     * @param request        the name and the other people
     * @return the group
     */
    ChatDirectConversationResponse createGroup(User user, UUID organizationId, ChatGroupCreateRequest request);

    /**
     * Renames a group; owner only.
     *
     * @param user           the owner
     * @param organizationId the request's organization
     * @param channelId      the group
     * @param request        the new name; blank removes it
     * @return the group
     */
    ChatDirectConversationResponse renameGroup(User user, UUID organizationId, UUID channelId,
                                               ChatGroupUpdateRequest request);

    /**
     * Adds people to a group; owner only. People already in it are skipped.
     *
     * @param user           the owner
     * @param organizationId the request's organization
     * @param channelId      the group
     * @param request        the people to add
     * @return the group
     */
    ChatDirectConversationResponse addMembers(User user, UUID organizationId, UUID channelId,
                                              ChatChannelMembersRequest request);

    /**
     * Removes someone from a group; owner only. Removing oneself is leaving.
     *
     * @param user           the owner
     * @param organizationId the request's organization
     * @param channelId      the group
     * @param userId         the member to remove
     */
    void removeMember(User user, UUID organizationId, UUID channelId, UUID userId);

    /**
     * Leaves a group. The owner hands it to the longest-standing member; the
     * last member deletes it.
     *
     * @param user           the member leaving
     * @param organizationId the request's organization
     * @param channelId      the group
     */
    void leaveGroup(User user, UUID organizationId, UUID channelId);

    /**
     * Deletes a group for everyone; owner only.
     *
     * @param user           the owner
     * @param organizationId the request's organization
     * @param channelId      the group
     */
    void deleteGroup(User user, UUID organizationId, UUID channelId);
}
