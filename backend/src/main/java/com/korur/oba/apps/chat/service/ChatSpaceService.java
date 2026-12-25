package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write operations for chat spaces.
 *
 * Every general channel lives in a space, so an organization needs a space
 * before its first general channel exists.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public interface ChatSpaceService {

    /**
     * Finds the first live space of an organization, the one a general
     * channel goes into when no space is named. An organization without a
     * live space first gets the space it starts with: named after the
     * organization and read by every member through its Everyone group.
     * Without a live Everyone group that space is created without it, and
     * only owners and admins read it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @return ID of the first live space
     */
    UUID findOrCreateDefaultSpace(UUID organizationId);

    /**
     * Creates a space at the end of the organization's order, with the
     * creator and the requested users named on it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the creator, an owner or admin
     * @param organizationId ID of the organization
     * @param request        name and the users to name besides the creator
     * @return the new space
     * @throws ValidationException VAL_CHAT_SPACE_LIMIT_REACHED or VAL_CHAT_SPACE_MEMBER_INVALID, or APP_VAL_002
     *                             for a user who may not open Chat
     */
    ChatSpaceResponse createSpace(User user, UUID organizationId, ChatSpaceCreateRequest request);

    /**
     * Renames a space, based on the version the client read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller, an owner or admin
     * @param organizationId ID of the organization
     * @param spaceId        ID of the space
     * @param request        the new name and the version read
     * @return the renamed space with its new version
     * @throws NotFoundException NOT_CHAT_SPACE_FOUND for a missing space or one of another organization
     * @throws ConflictException STA_CHAT_SPACE_VERSION_OUTDATED when the space was changed since the version read
     */
    ChatSpaceResponse updateSpace(User user, UUID organizationId, UUID spaceId, ChatSpaceUpdateRequest request);

    /**
     * Deletes an empty space; its readers lose it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @param spaceId        ID of the space
     * @throws NotFoundException NOT_CHAT_SPACE_FOUND for a missing space or one of another organization
     * @throws ConflictException STA_CHAT_SPACE_NOT_EMPTY while the space holds a live channel
     */
    void deleteSpace(UUID organizationId, UUID spaceId);

    /**
     * Names users on a space: any active member of the organization who may
     * open Chat, agents included. Users named already stay as they are.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller, an owner or admin
     * @param organizationId ID of the organization
     * @param spaceId        ID of the space
     * @param request        the users to name
     * @return the space
     * @throws NotFoundException   NOT_CHAT_SPACE_FOUND for a missing space or one of another organization
     * @throws ValidationException VAL_CHAT_SPACE_MEMBER_INVALID for a user who is no active member, or
     *                             VAL_MEMBER_WITHOUT_APP_ACCESS for a user who may not open Chat
     */
    ChatSpaceResponse addMembers(User user, UUID organizationId, UUID spaceId, ChatChannelMembersRequest request);

    /**
     * Takes a user off a space's list: an owner or admin removes anyone, any
     * other member only themselves. A user reached through an organization
     * group keeps reading the space. A user who no longer reads it loses the
     * subscriptions to its channels at once, and their seat in its voice
     * calls at the next voice reconciliation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller
     * @param organizationId ID of the organization
     * @param spaceId        ID of the space
     * @param userId         the user to take off the list
     * @throws NotFoundException  NOT_CHAT_SPACE_FOUND for a missing space or one the caller does not see
     * @throws ForbiddenException SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED when a member or guest removes someone else
     */
    void removeMember(User user, UUID organizationId, UUID spaceId, UUID userId);
}
