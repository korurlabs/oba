package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.controller.MailboxControllerConstant;
import com.korur.oba.apps.mail.dto.internal.MailFile;
import com.korur.oba.apps.mail.dto.request.MailboxMessageQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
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
    @Operation(summary = "List mail", description = "Keyset page, newest first: the newest mails, or those older "
            + "than the mail in before; view is inbox, later, drafts, sent, archive, blocked or trash of the caller's "
            + "own mailbox, or info or sales for that shared inbox")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller is not in that mailbox (STW_NOT_001), or the "
                    + "list no longer has the mail in before (STW_NOT_002)"),
            @ApiResponse(responseCode = "422", description = "No or an unknown view, a search over 200 characters, a "
                    + "before that is no mail id, an unreadOnly that is not true or false, or a limit outside 1 to "
                    + "100 (GEN_VAL_001)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxMessagePageResponse>> listMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject MailboxMessageQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.LIST_REQUEST);
        MailboxMessagePageResponse response = mailboxQueryService.listMail(request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.LIST_COMPLETED);
        return ResponseUtil.ok(MailboxControllerConstant.MAILS_RETRIEVED, response);
    }

    /**
     * Reads one mail.
     */
    @GetMapping("/messages/{mailId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Read a mail", description = "The HTML is filtered: no script, style, form or frame. "
            + "Pictures on other servers are left out unless showRemoteImages is true. The mail stays unread")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "The time zone is none (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001) or "
                    + "no mailbox (STW_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "The id has not the form of a mail's id (GEN_VAL_001)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxMessageResponse>> getMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "The mail, as a list named it", example = "own.eaaaaab")
            @PathVariable @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN,
                    message = MailboxConstant.MAIL_ID_REFUSED) String mailId,
            @Parameter(description = "Whether to show pictures from other servers, which tells the sender it was read")
            @RequestParam(defaultValue = "false") boolean showRemoteImages,
            @Parameter(description = "The user's time zone, which says when their day begins",
                    example = "Europe/Istanbul")
            @RequestParam(defaultValue = "UTC") ZoneId timeZone) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.GET_REQUEST);
        MailboxMessageResponse response = mailboxQueryService.getMail(mailId, showRemoteImages, timeZone);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.GET_COMPLETED);
        return ResponseUtil.ok(MailboxControllerConstant.MAIL_RETRIEVED, response);
    }

    /**
     * Downloads a file of a mail. It is always saved and never opened in the page: the browser gets no content type
     * to act on, and is told not to guess one.
     */
    @GetMapping("/messages/{mailId}/attachments/{attachmentId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Download a file of a mail", description = "The file as a download, at most 25 MB")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The file"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no such mail (MAIL_NOT_001) or "
                    + "mailbox (STW_NOT_001), or the file is not in it (MAIL_NOT_003) or gone (STW_NOT_003)"),
            @ApiResponse(responseCode = "422", description = "The file is too large (MAIL_VAL_001), the mail "
                    + "is blocked (MAIL_VAL_011), or an id "
                    + "has not the form of one (GEN_VAL_001)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<InputStreamResource> downloadAttachment(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "The mail, as a list named it", example = "own.eaaaaab")
            @PathVariable @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN,
                    message = MailboxConstant.MAIL_ID_REFUSED) String mailId,
            @Parameter(description = "The file, as the mail named it", example = "Gaaaaab")
            @PathVariable @Pattern(regexp = MailboxConstant.SERVER_ID_PATTERN,
                    message = MailboxConstant.FILE_ID_REFUSED) String attachmentId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.FILE_REQUEST);
        MailFile file = mailboxQueryService.openAttachment(mailId, attachmentId);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.FILE_COMPLETED);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.size())
                .cacheControl(CacheControl.noStore())
                .header(MailboxControllerConstant.HEADER_CONTENT_TYPE_OPTIONS,
                        MailboxControllerConstant.VALUE_NO_GUESSING)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.name(), StandardCharsets.UTF_8).build().toString())
                .body(new InputStreamResource(file.content()));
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
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no mailbox (STW_NOT_001)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<MailboxCountsResponse>> countMail(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.COUNT_REQUEST);
        MailboxCountsResponse response = mailboxQueryService.countMail();
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.COUNT_COMPLETED);
        return ResponseUtil.ok(MailboxControllerConstant.COUNTS_RETRIEVED, response);
    }
}
