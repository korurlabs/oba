package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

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
}
