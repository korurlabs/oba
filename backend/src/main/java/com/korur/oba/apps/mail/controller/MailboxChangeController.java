package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
import com.korur.oba.apps.mail.dto.request.MailboxInvitationAnswerRequest;
import com.korur.oba.apps.mail.dto.request.MailboxMoveRequest;
import com.korur.oba.apps.mail.dto.request.MailboxUndoRequest;
import com.korur.oba.apps.mail.dto.response.MailboxChangeResponse;
import com.korur.oba.apps.mail.service.MailboxChangeService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller for changing the signed-in user's mail. Every change answers with a token that undoes it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/mail")
@Tag(name = "Mail | Mailbox Changes", description = "APIs that move, delete and mark mail")
public class MailboxChangeController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxChangeController.class);

    private final MailboxChangeService mailboxChangeService;
    private final LoggingService loggingService;

    /**
     * Moves a mail to another folder of its mailbox.
     */
    @PostMapping("/messages/{mailId}/move")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Move a mail",
            description = "To inbox, later, archive or blocked. Moving to or from blocked also teaches the spam filter. "
                    + "A blocked mail in the trash goes back to blocked, whichever folder is named")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "Not a folder to move mail to (MAIL_VAL_002)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxChangeResponse>> moveMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable String mailId,
            @Valid @RequestBody MailboxMoveRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "move");
        MailboxChangeResponse response = mailboxChangeService.moveMail(mailId, request.folder());
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "move");
        return ResponseUtil.ok(MailboxControllerConstant.MAIL_MOVED, response);
    }

    /**
     * Deletes a mail.
     */
    @DeleteMapping("/messages/{mailId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Delete a mail",
            description = "Puts the mail in the trash of its mailbox, from where the undo or a move brings it back. "
                    + "The mail server destroys it there after 30 days")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "In the trash already; it stays there (MAIL_VAL_010)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxChangeResponse>> deleteMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "delete");
        MailboxChangeResponse response = mailboxChangeService.deleteMail(mailId);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "delete");
        return ResponseUtil.ok(MailboxControllerConstant.MAIL_DELETED, response);
    }

    /**
     * Marks a mail as read.
     */
    @PostMapping("/messages/{mailId}/read")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Mark a mail as read", description = "In a shared mailbox it is then read for everyone")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxChangeResponse>> markRead(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "read");
        MailboxChangeResponse response = mailboxChangeService.markRead(mailId);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "read");
        return ResponseUtil.ok(MailboxControllerConstant.MAIL_MARKED_READ, response);
    }

    /**
     * Answers the invitation in a mail.
     */
    @PostMapping("/messages/{mailId}/invitation-answer")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Answer an invitation",
            description = "The organizer is told. An event the calendar does not have yet is put in it")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "404",
                    description = "No such mail or no invitation (MAIL_NOT_001, MAIL_NOT_004)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxChangeResponse>> answerInvitation(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable String mailId,
            @Valid @RequestBody MailboxInvitationAnswerRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED,
                "invitation answer");
        MailboxChangeResponse response = mailboxChangeService.answerInvitation(mailId,
                request.answer());
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED,
                "invitation answer");
        return ResponseUtil.ok(MailboxControllerConstant.INVITATION_ANSWERED, response);
    }

    /**
     * Undoes a change of mail.
     */
    @PostMapping("/undo")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Undo a change", description = "Takes the undoToken a change answered with")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or refused by the mail server"),
            @ApiResponse(responseCode = "403", description = "No access, or no mailbox (MAIL_SEC_001, MAIL_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Too late, or already undone (MAIL_NOT_002)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<Void>> undoChange(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody MailboxUndoRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_RECEIVED, "undo");
        mailboxChangeService.undoChange(request.undoToken());
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.REQUEST_COMPLETED, "undo");
        return ResponseUtil.ok(MailboxControllerConstant.CHANGE_UNDONE);
    }
}
