package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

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
@Tag(name = "Mail | Mailbox Management", description = "APIs that save, send and answer mail")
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
            @ApiResponse(responseCode = "201", description = "Saved as a new draft"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such draft (MAIL_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "A wrong field (GEN_VAL_001), not an address the "
                    + "caller sends from (MAIL_VAL_003), over 50 recipients (MAIL_VAL_013), files too large together (STW_VAL_001) or gone "
                    + "(STW_VAL_002), or a full mailbox (STW_VAL_003)"),
            @ApiResponse(responseCode = "429", description = "Too many mails with files are on their way, or too many "
                    + "requests of the user; try again after Retry-After (MAIL_API_001, STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxDraftResponse>> saveDraft(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody MailboxWriteRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.DRAFT_REQUEST);
        MailboxDraftResponse response = mailboxWriteService.saveDraft(request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.DRAFT_COMPLETED);
        return ResponseUtil.created(MailboxControllerConstant.DRAFT_SAVED, response);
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
            @ApiResponse(responseCode = "200", description = "The outcome says whether it was sent"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "422",
                    description = "A wrong field (GEN_VAL_001), files too large together (STW_VAL_001) or gone "
                            + "(STW_VAL_002), a full mailbox (STW_VAL_003), no sendId (MAIL_VAL_008), "
                            + "not a sender (MAIL_VAL_003) or recipient (MAIL_VAL_004, with errorValues.recipients), "
                            + "over 50 recipients (MAIL_VAL_013), "
                            + "refused (MAIL_VAL_005)"),
            @ApiResponse(responseCode = "429", description = "Too many mails with files are on their way, or too many "
                    + "requests of the user; try again after Retry-After (MAIL_API_001, STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed and nothing was sent "
                    + "(STW_UPS_001), or it is unclear whether it was (MAIL_UPS_002)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxSentResponse>> sendMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody MailboxWriteRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.SEND_REQUEST);
        MailboxSentResponse response = mailboxWriteService.sendMail(request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.SEND_COMPLETED);
        return ResponseUtil.ok(MailboxControllerConstant.SENDING_ENDED, response);
    }

    /**
     * Replies to a mail.
     */
    @PostMapping("/messages/{mailId}/reply")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Reply to a mail",
            description = "To whoever wrote it, or with replyAll to everybody it was for. From the mailbox it arrived in "
                    + "or was sent from. It leaves after 20 seconds, once per sendId")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The outcome says whether it was sent"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001)"),
            @ApiResponse(responseCode = "422",
                    description = "A wrong field or id (GEN_VAL_001), files too large together (STW_VAL_001) or gone "
                            + "(STW_VAL_002), a full mailbox (STW_VAL_003), not a sender (MAIL_VAL_003) "
                            + "or recipient (MAIL_VAL_004), over 50 recipients (MAIL_VAL_013), "
                            + "refused (MAIL_VAL_005)"),
            @ApiResponse(responseCode = "429", description = "Too many mails with files are on their way, or too many "
                    + "requests of the user; try again after Retry-After (MAIL_API_001, STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed and nothing was sent "
                    + "(STW_UPS_001), or it is unclear whether it was (MAIL_UPS_002)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxSentResponse>> replyToMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "The mail to answer, as a list named it", example = "own.eaaaaab")
            @PathVariable @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN,
                    message = MailboxConstant.MAIL_ID_REFUSED) String mailId,
            @Valid @RequestBody MailboxReplyRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REPLY_REQUEST);
        MailboxSentResponse response = mailboxWriteService.replyToMail(mailId, request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REPLY_COMPLETED);
        return ResponseUtil.ok(MailboxControllerConstant.SENDING_ENDED, response);
    }

    /**
     * Uploads a file, to attach it to a mail.
     */
    @PostMapping(value = "/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Upload a file",
            description = "At most 25 MiB. The answer is sent along with the mail it is attached to")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Uploaded, to be attached to a mail"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "413", description = "The file is over 25 MiB (GEN_API_008)"),
            @ApiResponse(responseCode = "422", description = "The request has no file (MAIL_VAL_006)"),
            @ApiResponse(responseCode = "429", description = "The caller uploaded too much for now (STW_API_001), or "
                    + "too many files are on their way; try again after Retry-After (MAIL_API_001, STW_API_002, "
                    + "STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxAttachmentResponse>> uploadFile(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "The file, with its name and type", example = "offer.pdf")
            @RequestPart(value = MailboxConstant.PART_FILE, required = false) MultipartFile file) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.UPLOAD_REQUEST);
        MailboxAttachmentResponse response = mailboxWriteService.uploadFile(file);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.UPLOAD_COMPLETED);
        return ResponseUtil.created(MailboxControllerConstant.FILE_UPLOADED, response);
    }
}
