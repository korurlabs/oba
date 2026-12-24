package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatSpaceMember;

/**
 * Purpose:
 * Database access for {@link ChatSpaceMember}.
 *
 * Bigger picture:
 * A plain {@link JpaRepository}: a member row is a link without soft delete, so removing a member deletes it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ChatSpaceMemberRepository extends JpaRepository<ChatSpaceMember, UUID> {
}
