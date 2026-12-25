package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write operations for the groups (sections) of a chat space, which order
 * its channels under collapsible labels. A create and a rename answer the
 * space, whose groups are part of it; a delete answers nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-24
 */
public interface ChatSpaceGroupService {

    /**
     * Creates a group after the last group of its space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param user           the creator, an owner or admin
     * @param organizationId ID of the organization
     * @param spaceId        ID of the space
     * @param request        the name
     * @return the space
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException     NOT_CHAT_SPACE_FOUND
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException  VAL_CHAT_SPACE_GROUP_LIMIT_REACHED
     *                                                                              at 50 groups
     */
    ChatSpaceResponse createGroup(User user, UUID organizationId, UUID spaceId, ChatSpaceGroupCreateRequest request);

    /**
     * Renames a group, based on the version the client read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-25
     * @param user           the caller, an owner or admin
     * @param organizationId ID of the organization
     * @param spaceGroupId   ID of the group
     * @param request        the new name and the version read
     * @return the group's space, the group with its new version
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_CHAT_SPACE_GROUP_FOUND
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_CHAT_SPACE_GROUP_VERSION_OUTDATED
     *                                                                          when the group was renamed since
     */
    ChatSpaceResponse updateGroup(User user, UUID organizationId, UUID spaceGroupId,
                                  ChatSpaceGroupUpdateRequest request);

    /**
     * Deletes a group. Its channels stay in the space without a group, after
     * the space's channels that are in no group, in the order they had in the group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @param spaceGroupId   ID of the group
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_CHAT_SPACE_GROUP_FOUND
     */
    void deleteGroup(UUID organizationId, UUID spaceGroupId);
}
