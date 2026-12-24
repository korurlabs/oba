package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.controller.MailboxControllerConstant;
import com.korur.oba.apps.mail.dto.request.MailboxReplyRequest;
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDraftResponse;
import com.korur.oba.apps.mail.dto.response.MailboxSentResponse;
import com.korur.oba.apps.mail.service.MailboxWriteService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller for writing and sending mail as the signed-in user.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/mail")
@Tag(name = "Mail | Mail Writing", description = "APIs that save, send and answer mail")
public class MailboxWriteController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxWriteController.class);

    private final MailboxWriteService mailboxWriteService;
    private final LoggingService loggingService;

    /**
     * Saves a draft.
     */
    @PostMapping("/drafts")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Save a draft",
            description = "Replaces the draft it continues and answers with a new id, to continue with")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail or draft (MAIL_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "Not an address the caller sends from (MAIL_VAL_003)"),
            @ApiResponse(responseCode = "429", description = "Too many mails with files are on their way; try again "
                    + "after Retry-After (MAIL_API_001)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxDraftResponse>> saveDraft(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody MailboxWriteRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "draft");
        MailboxDraftResponse response = mailboxWriteService.saveDraft(request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "draft");
        return ResponseUtil.ok(MailboxControllerConstant.DRAFT_SAVED, response);
    }

    /**
     * Sends a mail.
     */
    @PostMapping("/messages")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Send a mail",
            description = "The mail leaves after 20 seconds; until then the undo makes it a draft again. A second "
                    + "request with the same sendId sends nothing and answers for the first one")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "422",
                    description = "Not a sender (MAIL_VAL_003) or recipient (MAIL_VAL_004), refused (MAIL_VAL_005), an "
                            + "address outside the organization (MAIL_VAL_006) or without a mailbox (MAIL_VAL_007)"),
            @ApiResponse(responseCode = "429", description = "Too many mails with files are on their way; try again "
                    + "after Retry-After (MAIL_API_001)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed and nothing was sent "
                    + "(STW_UPS_001), or it is unclear whether it was (MAIL_UPS_002)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxSentResponse>> sendMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody MailboxWriteRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "send");
        MailboxSentResponse response = mailboxWriteService.sendMail(request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "send");
        return ResponseUtil.ok(MailboxControllerConstant.MAIL_SENT, response);
    }

    /**
     * Replies to a mail.
     */
    @PostMapping("/messages/{mailId}/reply")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Reply to a mail",
            description = "From the mailbox the mail arrived in. The reply leaves after 20 seconds, once per sendId")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail or draft (MAIL_NOT_001)"),
            @ApiResponse(responseCode = "422",
                    description = "Not a sender (MAIL_VAL_003) or recipient (MAIL_VAL_004), refused (MAIL_VAL_005), an "
                            + "address outside the organization (MAIL_VAL_006) or without a mailbox (MAIL_VAL_007)"),
            @ApiResponse(responseCode = "429", description = "Too many mails with files are on their way; try again "
                    + "after Retry-After (MAIL_API_001)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed and nothing was sent "
                    + "(STW_UPS_001), or it is unclear whether it was (MAIL_UPS_002)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxSentResponse>> replyToMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable String mailId,
            @Valid @RequestBody MailboxReplyRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "reply");
        MailboxSentResponse response = mailboxWriteService.replyToMail(mailId, request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "reply");
        return ResponseUtil.ok(MailboxControllerConstant.MAIL_SENT, response);
    }

    /**
     * Uploads a file, to attach it to a mail.
     */
    @PostMapping(value = "/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Upload a file",
            description = "At most 12 MB. The answer is sent along with the mail it is attached to")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "413", description = "The file is too large"),
            @ApiResponse(responseCode = "429", description = "The caller uploaded too much for now (STW_API_001), or "
                    + "too many files are on their way; try again after Retry-After (MAIL_API_001, STW_API_002)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxAttachmentResponse>> uploadFile(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestParam("file") MultipartFile file) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "upload");
        MailboxAttachmentResponse response = mailboxWriteService.uploadFile(file);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "upload");
        return ResponseUtil.ok(MailboxControllerConstant.FILE_UPLOADED, response);
    }
}
