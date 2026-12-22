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
 * Repository interface for {@link ChatSpaceGroup} entity database operations.
 * Derived queries skip deleted groups.
 */
@Repository
public interface ChatSpaceGroupRepository extends SoftDeleteRepository<ChatSpaceGroup, UUID> {
}
