package com.korur.oba.apps.chat.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * A live organization group assigned to a space, with its name and type.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public interface ChatSpaceOrganizationGroupProjection {

    UUID getSpaceId();

    UUID getGroupId();

    String getName();

    String getType();
}
