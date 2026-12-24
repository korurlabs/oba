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
 * Purpose:
 * Database access for {@link ChatSpaceOrganizationGroup}.
 *
 * Bigger picture:
 * A plain {@link JpaRepository}: an assignment row is a link without soft delete, so unassigning deletes it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ChatSpaceOrganizationGroupRepository extends JpaRepository<ChatSpaceOrganizationGroup, UUID> {
}
