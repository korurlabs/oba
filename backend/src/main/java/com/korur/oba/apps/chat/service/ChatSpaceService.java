package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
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
}
