package com.korur.oba.connect.inbox.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.entity.InboxNotification;

/**
 * Repository interface for {@link InboxNotification} entity database operations.
 *
 * Lists of a user's notifications are filtered through Specifications, so every read can be
 * limited to the recipient and the organization of the request.
 */
@Repository
public interface InboxNotificationRepository
        extends JpaRepository<InboxNotification, UUID>, JpaSpecificationExecutor<InboxNotification> {
}
