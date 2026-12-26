package com.korur.oba.apps.mail.controller;

// 1. Framework-level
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
 * REST controller for changing the signed-in user's mail. Every change answers with a token that undoes it. It is
 * apart from {@link MailboxController}, which only reads: a request here writes to the mail server, and all of them
 * share the token and its rules.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/mail")
@Tag(name = "Mail | Mailbox Management", description = "APIs that move, delete and mark mail")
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
            description = "To inbox, later, archive or blocked. Moving to or from blocked also teaches the spam "
                    + "filter. A blocked mail in the trash goes back to blocked, whichever folder is named")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001) or "
                    + "no mailbox (STW_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "No folder to move mail to (MAIL_VAL_002, GEN_VAL_001), "
                    + "or the id has not the form of a mail's id (GEN_VAL_001)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxChangeResponse>> moveMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "The mail, as a list named it", example = "own.eaaaaab")
            @PathVariable @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN,
                    message = MailboxConstant.MAIL_ID_REFUSED) String mailId,
            @Valid @RequestBody MailboxMoveRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.MOVE_REQUEST);
        MailboxChangeResponse response = mailboxChangeService.moveMail(mailId, request.folder());
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.MOVE_COMPLETED);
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
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001) or "
                    + "no mailbox (STW_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "In the trash already; it stays there (MAIL_VAL_010), or "
                    + "the id has not the form of a mail's id (GEN_VAL_001)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxChangeResponse>> deleteMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "The mail, as a list named it", example = "own.eaaaaab")
            @PathVariable @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN,
                    message = MailboxConstant.MAIL_ID_REFUSED) String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.DELETE_REQUEST);
        MailboxChangeResponse response = mailboxChangeService.deleteMail(mailId);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.DELETE_COMPLETED);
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
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001) or "
                    + "no mailbox (STW_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "The id has not the form of a mail's id (GEN_VAL_001)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxChangeResponse>> markRead(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "The mail, as a list named it", example = "own.eaaaaab")
            @PathVariable @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN,
                    message = MailboxConstant.MAIL_ID_REFUSED) String mailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.READ_REQUEST);
        MailboxChangeResponse response = mailboxChangeService.markRead(mailId);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.READ_COMPLETED);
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
            @ApiResponse(responseCode = "400", description = "Not one of the answers (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001), no mailbox "
                    + "(STW_NOT_001), or there is no invitation to answer (MAIL_NOT_004)"),
            @ApiResponse(responseCode = "422",
                    description = "No answer or no id of a mail (GEN_VAL_001), or a full mailbox "
                            + "(STW_VAL_003)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxChangeResponse>> answerInvitation(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "The mail, as a list named it", example = "own.eaaaaab")
            @PathVariable @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN,
                    message = MailboxConstant.MAIL_ID_REFUSED) String mailId,
            @Valid @RequestBody MailboxInvitationAnswerRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.ANSWER_REQUEST);
        MailboxChangeResponse response = mailboxChangeService.answerInvitation(mailId, request.answer());
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.ANSWER_COMPLETED);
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
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "Too late: the mail is gone, was moved on or "
                    + "has left (MAIL_NOT_002), or the caller has no such mail (MAIL_NOT_001), mailbox "
                    + "(STW_NOT_001) or invitation (MAIL_NOT_004)"),
            @ApiResponse(responseCode = "409", description = "The mail was called back and is not sent, but could "
                    + "not be put back (MAIL_STA_001)"),
            @ApiResponse(responseCode = "422", description = "No token, or one over 8000 characters (GEN_VAL_001)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<Void>> undoChange(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody MailboxUndoRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.UNDO_REQUEST);
        mailboxChangeService.undoChange(request.undoToken());
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.UNDO_COMPLETED);
        return ResponseUtil.ok(MailboxControllerConstant.CHANGE_UNDONE);
    }
}
