package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.controller.MailboxControllerConstant;
import com.korur.oba.apps.mail.dto.request.MailboxEventQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxEventResponse;
import com.korur.oba.apps.mail.service.MailboxCalendarQueryService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller for the signed-in user's calendar.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/mail/calendar")
@Tag(name = "Mail | Calendar Management", description = "APIs that read the calendar beside the mail")
public class MailboxCalendarController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxCalendarController.class);

    private final MailboxCalendarQueryService mailboxCalendarQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the events of a period.
     */
    @GetMapping("/events")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List the events of a period",
            description = "Those that have a part in it, in order of their start; declined ones are left out. An "
                    + "event of whole days has dates instead of times")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Not signed in, or sign-in refused (GEN_AUT_001)"),
            @ApiResponse(responseCode = "403", description = "No access (MAIL_SEC_001, MAIL_SEC_002, STW_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "The caller has no mailbox (STW_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "No start, end or time zone, or one that cannot be read "
                    + "(GEN_VAL_001), or a period over 8 days or without a length (MAIL_VAL_012)"),
            @ApiResponse(responseCode = "429", description = "The user has too many requests at once (STW_API_003)"),
            @ApiResponse(responseCode = "502", description = "The mail server failed (STW_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "Mail is not available (MAIL_UPS_001)")
    })
    public ResponseEntity<CustomResponse<List<MailboxEventResponse>>> listEvents(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject MailboxEventQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.EVENTS_REQUEST);
        List<MailboxEventResponse> events = mailboxCalendarQueryService.listEvents(request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MailboxControllerConstant.EVENTS_COMPLETED);
        return ResponseUtil.ok(MailboxControllerConstant.EVENTS_LISTED, events);
    }
}
