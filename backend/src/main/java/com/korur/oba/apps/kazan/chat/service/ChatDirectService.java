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
 * A direct message is between two people, one per pair and organization. A
 * group chat holds 3 to 32 people; its creator owns it, and only the owner
 * adds, removes, renames and deletes. Any member may leave; an owner who
 * leaves hands the group to the longest-standing member, and the last member
 * to leave deletes it. Everyone in either must be an active person of the
 * organization (no agent, no guest) who may open Kazan. Each change of a group
 * is recorded as a system message in it.
 */
public interface ChatDirectService {

    /**
     * Opens the direct message with another person, creating it the first time.
     *
     * @param user           the caller
     * @param organizationId the request's organization
     * @param request        the other person
     * @return the conversation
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
