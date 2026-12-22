package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Repository interface for {@link ChatSpace} entity database operations.
 * Derived queries skip deleted spaces.
 */
@Repository
public interface ChatSpaceRepository extends SoftDeleteRepository<ChatSpace, UUID> {
}
