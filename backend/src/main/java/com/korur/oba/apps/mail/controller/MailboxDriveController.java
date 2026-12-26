package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.controller.MailboxControllerConstant;
import com.korur.oba.apps.mail.dto.request.MailboxDriveRequest;
import com.korur.oba.apps.mail.dto.response.MailboxDriveResponse;
import com.korur.oba.apps.mail.service.MailboxDriveService;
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
 * REST controller for saving files of mails in Drive.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/mail")
@Tag(name = "Mail | Mailbox Management", description = "APIs that save files of mails in Drive")
public class MailboxDriveController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxDriveController.class);

    private final MailboxDriveService mailboxDriveService;
    private final LoggingService loggingService;

    /**
     * Saves a file of a mail in Drive.
     */
    @PostMapping("/messages/{mailId}/attachments/{attachmentId}/drive")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Save a file of a mail in Drive", description = "The user needs Mail and Drive")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Saved"),
            @ApiResponse(responseCode = "400", description = "The request cannot be read (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access to Mail (MAIL_SEC_001, MAIL_SEC_002, "
                    + "STW_SEC_001) or to Drive (APP_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001) or "
                    + "mailbox (STW_NOT_001), the mail has no such file (MAIL_NOT_003, "
                    + "STW_NOT_003), or Drive has no such folder (DOC_NOT_003)"),
            @ApiResponse(responseCode = "422", description = "The file is too large (MAIL_VAL_001) or empty, the mail "
                    + "is blocked (MAIL_VAL_011), or an id has not the form of one (GEN_VAL_001)"),
            @ApiResponse(responseCode = "429", description = "Many files are on their way; Retry-After says when to "
                    + "try again (MAIL_API_001). Or the user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "500", description = "Oba could not keep the file (MAIL_INT_002) or Drive "
                    + "could not store it (AZR_UPS_001)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxDriveResponse>> saveAttachment(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(hidden = true) @GetUser User user,
            @Parameter(description = "The mail, with its mailbox", example = "own.Mabc123")
            @PathVariable @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN,
                    message = MailboxConstant.MAIL_ID_REFUSED) String mailId,
            @Parameter(description = "The file, as the mail lists it", example = "Gabc123")
            @PathVariable @Pattern(regexp = MailboxConstant.SERVER_ID_PATTERN,
                    message = MailboxConstant.FILE_ID_REFUSED) String attachmentId,
            @Valid @RequestBody MailboxDriveRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.DRIVE_REQUEST);
        MailboxDriveResponse response = mailboxDriveService.saveAttachment(organizationId, user, mailId,
                attachmentId, request.folderId());
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.DRIVE_COMPLETED);
        return ResponseUtil.created(MailboxControllerConstant.FILE_SAVED, response);
    }
}
