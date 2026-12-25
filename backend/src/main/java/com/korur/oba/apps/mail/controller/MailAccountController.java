package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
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
import com.korur.oba.apps.mail.constant.controller.MailboxControllerConstant;
import com.korur.oba.apps.mail.dto.response.MailAccountSyncResponse;
import com.korur.oba.apps.mail.service.MailAccountQueueService;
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
 * REST controller for the mail accounts of an organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/mail")
@Tag(name = "Mail | Account Management", description = "APIs for the mail accounts of an organization")
public class MailAccountController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailAccountController.class);

    private final MailAccountQueueService mailAccountQueueService;
    private final LoggingService loggingService;

    /**
     * Gives every active member their mailbox.
     */
    @PostMapping("/accounts/sync")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Give every active member their mailbox",
            description = "For members who joined before the organization had a mail domain. It runs in the background "
                    + "and can be asked for again: a mailbox that is right stays as it is")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "202", description = "Queued"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "Not an administrator, or no access to Mail "
                    + "(APP_SEC_001)"),
            @ApiResponse(responseCode = "422", description = "The organization has no mail domain (MAIL_VAL_009)"),
            @ApiResponse(responseCode = "503", description = "Oba has no key to manage the mail server's accounts "
                    + "(MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailAccountSyncResponse>> syncAccounts(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(hidden = true) @GetUser User user) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.ACCOUNTS_REQUEST);
        MailAccountSyncResponse response = mailAccountQueueService.queueAccounts(organizationId, user);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.ACCOUNTS_COMPLETED);
        return ResponseUtil.accepted(MailboxControllerConstant.ACCOUNTS_QUEUED, response);
    }
}
