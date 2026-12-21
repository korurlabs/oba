package com.korur.oba.connect.inbox.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.controller.InboxControllerLogConstant;
import com.korur.oba.connect.inbox.constant.controller.InboxControllerResponseConstant;
import com.korur.oba.connect.inbox.dto.response.InboxUnreadCountResponse;
import com.korur.oba.connect.inbox.service.InboxQueryService;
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
 * Serves the signed-in member's own inbox in the organization of the request.
 *
 * Bigger picture:
 * Every member has an inbox, so a GUEST may read it too. The organization comes from the header that
 * {@link RequiredUserAccess} checks and the recipient is always the signed-in user, so no request can name
 * another member's inbox. Which apps count is decided by {@link InboxQueryService}.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/inbox/notifications")
@Tag(name = "Inbox | Notification Management", description = "In-app notifications of the signed-in member")
public class InboxController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(InboxController.class);

    private final InboxQueryService inboxQueryService;
    private final LoggingService loggingService;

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
}
