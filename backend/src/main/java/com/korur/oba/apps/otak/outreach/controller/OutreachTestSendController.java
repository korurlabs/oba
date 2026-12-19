package com.korur.oba.apps.otak.outreach.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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
import lombok.RequiredArgsConstructor;

import jakarta.validation.Valid;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.controller.OutreachTestSendControllerLogConstant;
import com.korur.oba.apps.otak.outreach.constant.controller.OutreachTestSendControllerResponseConstant;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendConversionRequest;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendRequest;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.service.OutreachTestSendQueryService;
import com.korur.oba.apps.otak.outreach.service.OutreachTestSendService;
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
 * REST controller for the test sends of an outreach, under
 * /otak/outreaches/{outreachId}/test-sends: rehearsals of a MAIL outreach's mail sent to an
 * internal address, each kept with what the mail looked like. Test sends never count as
 * outreaches and never appear in the outreach list. Under
 * /otak/outreaches/{outreachId}/test-send-conversion an older rehearsal that was itself sent
 * as an outreach becomes a test send of the real outreach.
 *
 * Access: every member reads the test sends and only admins and owners send one, checked by
 * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} through
 * {@link RequiredUserAccess} before the method runs; a GUEST reads nothing, because a test
 * shows the organization's mail, and a member sends nothing, because a test goes out from a
 * company mailbox. Only admins and owners convert an outreach, because the conversion deletes it. The header's organization is passed to the service, which
 * reads the outreach within it, so the test sends of another organization's outreach answer
 * not found.
 *
 * The controller holds no rule of its own: it logs the request, calls
 * {@link OutreachTestSendService} or {@link OutreachTestSendQueryService}, and wraps the result in a {@link CustomResponse}
 * through {@link ResponseUtil}.
 *
 * Clients: the Otak web app (the test sends tab of an outreach) and the oba CLI
 * (oba otak outreach test, oba otak outreach test-sends and oba otak outreach convert-test).
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/otak/outreaches/{outreachId}")
@Tag(name = "Otak Outreach Test Sends", description = "Test sends of an outreach: rehearsals of its mail to an "
        + "internal address")
public class OutreachTestSendController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OutreachTestSendController.class);

    private final OutreachTestSendService outreachTestSendService;
    private final OutreachTestSendQueryService outreachTestSendQueryService;
    private final LoggingService loggingService;

    /**
     * POST /otak/outreaches/{outreachId}/test-sends: sends the current mail of a DRAFT or FAILED
     * MAIL outreach as a test to an internal address and records it. The outreach stays as it is.
     *
     * @param organizationId the organization from the X-Organization-ID header
     * @param user           the authenticated user, resolved by {@link GetUser}
     * @param outreachId     the outreach identifier
     * @param request        the mail sender and the internal recipient
     * @return 201 with the stored test send
     */
    @PostMapping("/test-sends")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Send outreach test", description = "Sends the current mail of a DRAFT or FAILED MAIL "
            + "outreach, built exactly as a real send builds it, from a mail sender of the organization to one address "
            + "of an active member or a mail sender of the organization, and keeps the subject, body and attachment "
            + "names. The outreach keeps its status and content; a failed send stores nothing. Organization admins and "
            + "owners only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Test sent and recorded"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), not a "
                    + "member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Outreach or mail sender not found or of another "
                    + "organization (OTK_NOT_005, OTK_NOT_006)"),
            @ApiResponse(responseCode = "409", description = "Outreach sent or being sent (OTK_STA_011)"),
            @ApiResponse(responseCode = "422", description = "Invalid request body (GEN_VAL_001); not a MAIL outreach "
                    + "(OTK_VAL_014); recipient not an address of the organization (OTK_VAL_020); shared mailbox no "
                    + "longer in the tenant (OTK_VAL_004); attachments and signature pictures over 3 MB together "
                    + "(OTK_VAL_008); signature template no longer usable (OTK_VAL_018)"),
            @ApiResponse(responseCode = "500", description = "Internal server error, among them an attachment that "
                    + "could not be read (AZR_UPS_002)"),
            @ApiResponse(responseCode = "502", description = "Microsoft Graph failed (NTF_UPS_001) or Oba's Graph app "
                    + "lacks User.Read.All (NTF_UPS_003) or Mail.Send (NTF_UPS_004); nothing is stored")
    })
    public ResponseEntity<CustomResponse<OutreachTestSendResponse>> sendOutreachTest(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID outreachId,
            @RequestBody @Valid OutreachTestSendRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OutreachTestSendControllerLogConstant.OUTREACH_TEST_SEND_REQUEST);

        OutreachTestSendResponse response = outreachTestSendService.send(organizationId, user, outreachId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OutreachTestSendControllerLogConstant.OUTREACH_TEST_SEND_COMPLETED);

        return ResponseUtil.created(OutreachTestSendControllerResponseConstant.RESPONSE_OUTREACH_TEST_SENT, response);
    }

    /**
     * POST /otak/outreaches/{outreachId}/test-send-conversion: turns a sent rehearsal outreach
     * into a test send of the target outreach and deletes the rehearsal with its mail and files.
     *
     * @param organizationId the organization from the X-Organization-ID header
     * @param user           the authenticated user, resolved by {@link GetUser}
     * @param outreachId     the sent rehearsal outreach
     * @param request        the outreach that receives the test send
     * @return 201 with the stored test send, under the target outreach
     */
    @PostMapping("/test-send-conversion")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Convert outreach into test send", description = "Turns a SENT MAIL outreach whose "
            + "recipient was an active member or a mail sender of the organization into a test send of another MAIL "
            + "outreach of the organization, in any status, keeping its subject, body, attachment names, recipient, "
            + "send time and sender, then deletes the converted outreach with its mail and attachment files. All or "
            + "nothing. Organization admins and owners only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Outreach converted; the new test send"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), not a "
                    + "member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Either outreach not found or of another organization "
                    + "(OTK_NOT_005)"),
            @ApiResponse(responseCode = "409", description = "Converted outreach not SENT (OTK_STA_011)"),
            @ApiResponse(responseCode = "422", description = "Invalid request body or target equal to the converted "
                    + "outreach (GEN_VAL_001); either outreach not MAIL (OTK_VAL_014); converted outreach sent to an "
                    + "address outside the organization (OTK_VAL_020)"),
            @ApiResponse(responseCode = "500", description = "Internal server error; nothing changed")
    })
    public ResponseEntity<CustomResponse<OutreachTestSendResponse>> convertOutreachToTestSend(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID outreachId,
            @RequestBody @Valid OutreachTestSendConversionRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OutreachTestSendControllerLogConstant.OUTREACH_TEST_CONVERSION_REQUEST);

        OutreachTestSendResponse response = outreachTestSendService.convert(organizationId, user, outreachId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OutreachTestSendControllerLogConstant.OUTREACH_TEST_CONVERSION_COMPLETED);

        return ResponseUtil.created(OutreachTestSendControllerResponseConstant.RESPONSE_OUTREACH_CONVERTED_TO_TEST_SEND,
                response);
    }

    /**
     * GET /otak/outreaches/{outreachId}/test-sends: lists every test send of an outreach,
     * unpaged, newest first.
     *
     * @param organizationId the organization from the X-Organization-ID header
     * @param outreachId     the outreach identifier
     * @return 200 with the test sends, empty when the outreach has none
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#NOT_OUTREACH_FOUND}
     *         (OTK_NOT_005, 404) when the organization has no outreach with the id
     */
    @GetMapping("/test-sends")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List outreach test sends", description = "Every test send of one outreach of the "
            + "organization, not paged, newest first: recipient, sender address, subject, body and attachment names "
            + "as the mail was when the test went out.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "GUEST role in the organization (ORG_SEC_003), not a "
                    + "member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Outreach not found or of another organization "
                    + "(OTK_NOT_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<OutreachTestSendResponse>>> listOutreachTests(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID outreachId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OutreachTestSendControllerLogConstant.OUTREACH_TEST_LIST_REQUEST);

        List<OutreachTestSendResponse> response = outreachTestSendQueryService.list(organizationId, outreachId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OutreachTestSendControllerLogConstant.OUTREACH_TEST_LIST_COMPLETED, response.size());

        return ResponseUtil.ok(OutreachTestSendControllerResponseConstant.RESPONSE_OUTREACH_TEST_LIST_RETRIEVED,
                response);
    }
}
