package com.korur.oba.connect.inbox.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.dto.request.InboxNotificationQueryRequest;
import com.korur.oba.connect.inbox.dto.response.InboxNotificationResponse;

/**
 * Purpose:
 * Reads the inbox of a member within one organization.
 *
 * Bigger picture:
 * Every read answers only for the member's own notifications, from the apps the member can open now. The
 * implementation is {@link com.korur.oba.connect.inbox.service.impl.InboxQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
public interface InboxQueryService {

    // Counts the user's unread notifications in the organization; 0 when the user can open no app there.
    int countUnread(UUID organizationId, UUID userId);

    // Lists one page of the user's notifications in the organization, newest first. The filters of the request
    // only narrow what the user may see; the page is empty when the user can open no app there.
    Page<InboxNotificationResponse> listNotifications(UUID organizationId, UUID userId,
            InboxNotificationQueryRequest request);
}
