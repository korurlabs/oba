package com.korur.oba.apps.kaya.duty.controller;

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
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.constant.controller.DutyControllerLogConstant;
import com.korur.oba.apps.kaya.duty.constant.controller.DutyControllerResponseConstant;
import com.korur.oba.apps.kaya.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.duty.service.DutyService;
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
 * Purpose:
 * Exposes the duties of an organization over REST. An admin or owner with Kaya access reads one duty or
 * creates one.
 *
 * Bigger picture:
 * The way into the duty domain. Role and app access are checked before a handler runs, and the service does the work.
 * A duty sets what an agent does every day, so only a person manages one: an agent is refused, whatever its role.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kaya/duties")
@Tag(name = "Kaya | Duty Management", description = "Duties of an organization")
public class DutyController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyController.class);

    private final DutyQueryService dutyQueryService;
    private final DutyService dutyService;
    private final LoggingService loggingService;

    @GetMapping("/{id}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Read duty",
            description = "One duty of the organization, with its agent, its people and its repository by name")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header, or malformed duty id (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "No valid token"),
            @ApiResponse(responseCode = "403", description = "Account not provisioned or not active (GEN_SEC_002), "
                    + "not a member (ORG_SEC_001), role below ADMIN (ORG_SEC_003), organization disabled "
                    + "(ORG_SEC_005), no Kaya access (APP_SEC_001), or the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Duty not found or of another organization "
                    + "(KAY_DTY_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DutyDetailResponse>> getDuty(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID id) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_GET_REQUEST);

        DutyDetailResponse response = dutyQueryService.getDuty(user, organizationId, id);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_GET_COMPLETED);
        return ResponseUtil.ok(DutyControllerResponseConstant.RESPONSE_DUTY_RETRIEVED, response);
    }

    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create duty",
            description = "A new duty of the organization. It starts STOPPED, with the caller as its approver")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Duty created"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header, or malformed body (GEN_API_001), with the field in errorValues when "
                    + "an id is not a UUID"),
            @ApiResponse(responseCode = "401", description = "No valid token"),
            @ApiResponse(responseCode = "403", description = "Account not provisioned or not active (GEN_SEC_002), "
                    + "not a member (ORG_SEC_001), role below ADMIN (ORG_SEC_003), organization disabled "
                    + "(ORG_SEC_005), no Kaya access (APP_SEC_001), or the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Repository not found or of another organization "
                    + "(KAY_NF_001)"),
            @ApiResponse(responseCode = "422", description = "A field breaks its rule, named in errorValues "
                    + "(GEN_VAL_001), the agent is not an active agent of the organization (KAY_DTY_003), the named "
                    + "person is not an active person of it (KAY_DTY_004), the agent or the named person has no Kaya "
                    + "access (APP_VAL_002), or the repository is archived (KAY_VAL_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DutyDetailResponse>> createDuty(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody DutyCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_CREATE_REQUEST);

        DutyDetailResponse response = dutyService.createDuty(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_CREATE_COMPLETED);
        return ResponseUtil.created(DutyControllerResponseConstant.RESPONSE_DUTY_CREATED, response);
    }
}
