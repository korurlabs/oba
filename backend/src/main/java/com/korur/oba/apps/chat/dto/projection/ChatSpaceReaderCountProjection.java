package com.korur.oba.apps.chat.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The number of readers of a live space, each user counted once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface ChatSpaceReaderCountProjection {

    UUID getSpaceId();

    Long getReaderCount();
}
