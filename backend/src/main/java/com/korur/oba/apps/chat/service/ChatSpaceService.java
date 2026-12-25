package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceLayoutRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrderRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrganizationGroupsRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceLayoutResponse;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.shrine.access.event.OrganizationGroupMembersChangedEvent;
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
     * creator and the requested users named on it and the requested
     * organization groups assigned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the creator, an owner or admin
     * @param organizationId ID of the organization
     * @param request        name, the users to name besides the creator and the groups to assign
     * @return the new space
     * @throws ValidationException VAL_CHAT_SPACE_LIMIT_REACHED, VAL_CHAT_SPACE_MEMBER_INVALID or
     *                             VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED, or APP_VAL_002 for a user who
     *                             may not open Chat
     * @throws NotFoundException   APP_NOT_001 for a group that is missing, deleted or of another organization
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

    /**
     * Assigns organization groups to a space; groups assigned already stay.
     * Every member a group reaches reads the space from then on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller, an owner or admin
     * @param organizationId ID of the organization
     * @param spaceId        ID of the space
     * @param request        the groups to assign
     * @return the space
     * @throws NotFoundException   NOT_CHAT_SPACE_FOUND for a missing space or one of another organization,
     *                             NOT_GROUP_FOUND for a group that is missing, deleted or of another organization
     * @throws ValidationException VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED above 50 groups on the space
     */
    ChatSpaceResponse addOrganizationGroups(User user, UUID organizationId, UUID spaceId,
                                            ChatSpaceOrganizationGroupsRequest request);

    /**
     * Takes an organization group off a space. Its members who no longer
     * read the space by another path lose the subscriptions to its channels
     * at once, and their seat in its voice calls at the next voice
     * reconciliation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @param spaceId        ID of the space
     * @param groupId        ID of the organization group
     * @throws NotFoundException NOT_CHAT_SPACE_FOUND for a missing space or one of another organization,
     *                           NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND when the group is not assigned to it
     */
    void removeOrganizationGroup(UUID organizationId, UUID spaceId, UUID groupId);

    /**
     * Applies a committed change of an organization group's members to the
     * spaces the group is assigned to, deleted group included, in a
     * transaction of its own. In each space, the users who gained or lost it
     * hear of it, and a lost reader's seat in its voice calls goes at the next
     * voice reconciliation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param event the users who joined or left the group
     */
    void applyOrganizationGroupMembersChange(OrganizationGroupMembersChangedEvent event);

    /**
     * Sets the organization's shared space order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param user           the caller, an owner or admin
     * @param organizationId ID of the organization
     * @param request        every live space, first on top
     * @return the spaces as the caller sees them, in the new order, with their new versions
     * @throws ConflictException STA_CHAT_SPACE_LAYOUT_STALE when the request does not name exactly the live spaces;
     *                           STA_CHAT_SPACE_VERSION_OUTDATED when it names a space with an outdated version
     */
    List<ChatSpaceResponse> orderSpaces(User user, UUID organizationId, ChatSpaceOrderRequest request);

    /**
     * Sets a space's shared layout: the order of its ungrouped channels, of its
     * groups and of the channels in each group, which may move a channel between groups.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param user           the caller, an owner or admin
     * @param organizationId ID of the organization
     * @param spaceId        ID of the space
     * @param request        every live channel and group of the space, in order
     * @return the space, with the new versions of its groups and channels; the space's own version is unchanged
     * @throws NotFoundException NOT_CHAT_SPACE_FOUND for a missing space or one of another organization
     * @throws ConflictException STA_CHAT_SPACE_LAYOUT_STALE when the request does not name exactly the live
     *                           channels and groups of the space; STA_CHAT_SPACE_VERSION_OUTDATED when it names
     *                           one with an outdated version
     */
    ChatSpaceLayoutResponse updateLayout(User user, UUID organizationId, UUID spaceId, ChatSpaceLayoutRequest request);
}
