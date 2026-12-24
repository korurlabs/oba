package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Database access for {@link ChatSpaceGroup}.
 *
 * Bigger picture:
 * Extends {@link SoftDeleteRepository} because space groups are soft-deleted: derived queries skip deleted groups.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ChatSpaceGroupRepository extends SoftDeleteRepository<ChatSpaceGroup, UUID> {
}
