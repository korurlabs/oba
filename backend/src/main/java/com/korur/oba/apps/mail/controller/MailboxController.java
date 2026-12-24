package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.controller.MailboxControllerConstant;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.service.MailboxQueryService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller for reading the signed-in user's mail.
 *
 * The organization decides whether the user may open the Mail app; the mail server decides, from the user's own
 * sign-in, which mailboxes they may open. There is no user id in any request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/mail")
@Tag(name = "Mail | Mailbox Management", description = "Mail reading APIs")
public class MailboxController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxController.class);

    private final MailboxQueryService mailboxQueryService;
    private final LoggingService loggingService;

    /**
     * Lists a page of the mails of a folder or of a shared inbox.
     */
    @GetMapping("/messages")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List mail", description = "Keyset page, newest first: the newest mails, or those older than the mail "
            + "in before; view is inbox, later, drafts, sent, archive or blocked of the caller's own mailbox, or info or "
            + "sales for that shared inbox")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Unknown view"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "The caller is not in that mailbox (STW_NOT_001), or the "
                    + "list no longer has the mail in before (STW_NOT_002)"),
            @ApiResponse(responseCode = "422", description = "A search over 200 characters, a before that is no mail "
                    + "id, or a limit outside 1 to 100 (GEN_VAL_001)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxMessagePageResponse>> listMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestParam MailboxView view,
            @RequestParam(required = false) @Size(max = MailboxConstant.SEARCH_MAX_LENGTH) String search,
            @RequestParam(required = false) @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN) String before,
            @RequestParam(defaultValue = MailboxConstant.PAGE_DEFAULT_SIZE) @Min(1)
            @Max(MailboxConstant.PAGE_MAX_SIZE) int limit) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "list");
        MailboxMessagePageResponse response = mailboxQueryService.listMail(view, search, before, limit);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "list");
        return ResponseUtil.ok(MailboxControllerConstant.MAILS_RETRIEVED, response);
    }

    /**
     * Counts the mail of the menu's folders.
     */
    @GetMapping("/counts")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Count mail", description = "The unread mail of the inbox and all mail of later, drafts "
            + "and blocked, in the caller's own mailbox")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "The caller has no mailbox (STW_NOT_001)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxCountsResponse>> countMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "count");
        MailboxCountsResponse response = mailboxQueryService.countMail();
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "count");
        return ResponseUtil.ok(MailboxControllerConstant.COUNTS_RETRIEVED, response);
    }
}
