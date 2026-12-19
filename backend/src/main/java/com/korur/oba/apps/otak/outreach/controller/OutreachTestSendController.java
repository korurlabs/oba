package com.korur.oba.apps.otak.outreach.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.controller.OutreachTestSendControllerLogConstant;
import com.korur.oba.apps.otak.outreach.constant.controller.OutreachTestSendControllerResponseConstant;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.service.OutreachTestSendQueryService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller for the test sends of an outreach, under
 * /otak/outreaches/{outreachId}/test-sends: rehearsals of a MAIL outreach's mail sent to an
 * internal address, each kept with what the mail looked like. Test sends never count as
 * outreaches and never appear in the outreach list.
 *
 * Access: every member reads the test sends, checked by
 * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} through
 * {@link RequiredUserAccess} before the method runs; a GUEST reads nothing, because a test
 * shows the organization's mail. The header's organization is passed to the service, which
 * reads the outreach within it, so the test sends of another organization's outreach answer
 * not found.
 *
 * The controller holds no rule of its own: it logs the request, calls
 * {@link OutreachTestSendQueryService}, and wraps the result in a {@link CustomResponse}
 * through {@link ResponseUtil}.
 *
 * Clients: the Otak web app (the test sends tab of an outreach) and the oba CLI
 * (oba otak outreach test-sends).
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/otak/outreaches/{outreachId}/test-sends")
@Tag(name = "Otak Outreach Test Sends", description = "Test sends of an outreach: rehearsals of its mail to an "
        + "internal address")
public class OutreachTestSendController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OutreachTestSendController.class);

    private final OutreachTestSendQueryService outreachTestSendQueryService;
    private final LoggingService loggingService;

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
    @GetMapping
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
