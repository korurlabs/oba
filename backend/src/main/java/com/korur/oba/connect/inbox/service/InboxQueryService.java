package com.korur.oba.connect.inbox.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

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
 * @updated 2026-12-21
 */
public interface InboxQueryService {

    // Counts the user's unread notifications in the organization; 0 when the user can open no app there.
    int countUnread(UUID organizationId, UUID userId);
}
