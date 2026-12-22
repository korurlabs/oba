package com.korur.oba.connect.inbox.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Tells a member how many unread notifications their inbox holds in one organization.
 *
 * Bigger picture:
 * The number is always the total over every app the member can open, so a badge that shows it does not
 * change with the filters of a list.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param unreadCount the number of unread notifications, 0 when there are none
 */
@Schema(description = "Number of unread inbox notifications of the signed-in member")
public record InboxUnreadCountResponse(

        @Schema(description = "Unread notifications in the organization, over every app the member can open; "
                + "0 when there are none", example = "3")
        int unreadCount
) {
}
