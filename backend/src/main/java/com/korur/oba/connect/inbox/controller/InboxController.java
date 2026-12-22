package com.korur.oba.connect.inbox.controller;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.controller.InboxControllerLogConstant;
import com.korur.oba.connect.inbox.constant.controller.InboxControllerResponseConstant;
import com.korur.oba.connect.inbox.dto.request.InboxNotificationQueryRequest;
import com.korur.oba.connect.inbox.dto.response.InboxNotificationResponse;
import com.korur.oba.connect.inbox.dto.response.InboxUnreadCountResponse;
import com.korur.oba.connect.inbox.service.InboxQueryService;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Serves the signed-in member's own inbox in the organization of the request and marks its notifications as read.
 *
 * Bigger picture:
 * Every member has an inbox, so a GUEST may use it too. The organization comes from the header that
 * {@link RequiredUserAccess} checks and the recipient is always the signed-in user, so no request can name
 * another member's inbox. Which apps are shown and counted is decided by {@link InboxQueryService}, and which
 * notifications can be marked as read by {@link InboxService}.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/inbox/notifications")
@Tag(name = "Inbox | Notification Management", description = "In-app notifications of the signed-in member")
public class InboxController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(InboxController.class);

    private final InboxQueryService inboxQueryService;
    private final InboxService inboxService;
    private final LoggingService loggingService;

    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List notifications", description = "One page of the caller's notifications in the "
            + "organization, over every app the caller can open. The order is fixed, newest first, so sortBy and "
            + "sortDirection have no effect. An app the caller cannot open gives an empty page")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "Not signed in"),
            @ApiResponse(responseCode = "403", description = "Account unknown or not active (GEN_SEC_002), no active "
                    + "membership or organization disabled (ORG_SEC_001, ORG_SEC_005), or an API token of another "
                    + "organization (GEN_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid paging, filter or sort direction (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<InboxNotificationResponse>>> listNotifications(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject InboxNotificationQueryRequest request) {
        // Record the start; the log line already says who asks and in which organization.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, InboxControllerLogConstant.LIST_REQUEST);
        // Read the page of the caller's own notifications in this organization.
        Page<InboxNotificationResponse> notificationPage =
                inboxQueryService.listNotifications(organizationId, user.getId(), request);
        // Record how many notifications the caller gets and how many there are.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, InboxControllerLogConstant.LIST_COMPLETED,
                notificationPage.getNumberOfElements(), notificationPage.getTotalElements());
        return ResponseUtil.ok(InboxControllerResponseConstant.RESPONSE_NOTIFICATIONS_RETRIEVED, notificationPage);
    }

    @GetMapping("/unread-count")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Count unread notifications", description = "The number of the caller's unread notifications "
            + "in the organization, over every app the caller can open; 0 when there are none. Takes no filters")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed X-Organization-ID "
                    + "header"),
            @ApiResponse(responseCode = "401", description = "Not signed in"),
            @ApiResponse(responseCode = "403", description = "Account unknown or not active (GEN_SEC_002), no active "
                    + "membership or organization disabled (ORG_SEC_001, ORG_SEC_005), or an API token of another "
                    + "organization (GEN_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<InboxUnreadCountResponse>> countUnread(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        // Record the start; the log line already says who asks and in which organization.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, InboxControllerLogConstant.UNREAD_COUNT_REQUEST);
        // Count the caller's own unread notifications in this organization.
        int unreadCount = inboxQueryService.countUnread(organizationId, user.getId());
        // Record the number the caller gets.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, InboxControllerLogConstant.UNREAD_COUNT_COMPLETED,
                unreadCount);
        return ResponseUtil.ok(InboxControllerResponseConstant.RESPONSE_UNREAD_COUNT_RETRIEVED,
                new InboxUnreadCountResponse(unreadCount));
    }

    @PutMapping("/{notificationId}/read")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Mark a notification as read", description = "Marks one of the caller's notifications as "
            + "read and returns the unread count after it. A notification that was already read keeps its read time")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed notification id (GEN_API_001), or missing "
                    + "(GEN_API_007) or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "Not signed in"),
            @ApiResponse(responseCode = "403", description = "Account unknown or not active (GEN_SEC_002), no active "
                    + "membership or organization disabled (ORG_SEC_001, ORG_SEC_005), or an API token of another "
                    + "organization (GEN_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "No notification with this id that the caller can see "
                    + "in the organization (INB_NOT_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<InboxUnreadCountResponse>> markRead(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID notificationId) {
        // Record the start; the log line already says who asks and in which organization.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, InboxControllerLogConstant.MARK_READ_REQUEST);
        // Mark the caller's own notification as read and count what is left.
        InboxUnreadCountResponse remaining = inboxService.markRead(organizationId, user.getId(), notificationId);
        // Record the number the caller gets.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, InboxControllerLogConstant.MARK_READ_COMPLETED,
                remaining.unreadCount());
        return ResponseUtil.ok(InboxControllerResponseConstant.RESPONSE_NOTIFICATION_READ, remaining);
    }

    @PutMapping("/read-all")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Mark all notifications as read", description = "Marks every unread notification of the "
            + "caller in the organization as read, over every app the caller can open, and returns the unread count "
            + "after it")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed X-Organization-ID "
                    + "header"),
            @ApiResponse(responseCode = "401", description = "Not signed in"),
            @ApiResponse(responseCode = "403", description = "Account unknown or not active (GEN_SEC_002), no active "
                    + "membership or organization disabled (ORG_SEC_001, ORG_SEC_005), or an API token of another "
                    + "organization (GEN_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<InboxUnreadCountResponse>> markAllRead(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        // Record the start; the log line already says who asks and in which organization.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, InboxControllerLogConstant.MARK_ALL_READ_REQUEST);
        // Mark all the caller's own notifications as read and count what is left.
        InboxUnreadCountResponse remaining = inboxService.markAllRead(organizationId, user.getId());
        // Record the number the caller gets.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, InboxControllerLogConstant.MARK_ALL_READ_COMPLETED,
                remaining.unreadCount());
        return ResponseUtil.ok(InboxControllerResponseConstant.RESPONSE_ALL_NOTIFICATIONS_READ, remaining);
    }
}
