package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;

/**
 * Repository interface for {@link ChatSpaceOrganizationGroup} entity database operations.
 */
@Repository
public interface ChatSpaceOrganizationGroupRepository extends JpaRepository<ChatSpaceOrganizationGroup, UUID> {
}
