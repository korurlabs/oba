package com.korur.oba.apps.skills.duty.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.constant.controller.DutyControllerLogConstant;
import com.korur.oba.apps.skills.duty.constant.controller.DutyControllerResponseConstant;
import com.korur.oba.apps.skills.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyQueryRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyStartRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.skills.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.skills.duty.dto.response.DutyListResponse;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.apps.skills.duty.service.DutyService;
import com.korur.oba.apps.skills.dutyjournal.dto.request.DutyJournalEntryQueryRequest;
import com.korur.oba.apps.skills.dutyjournal.dto.response.DutyJournalEntryListResponse;
import com.korur.oba.apps.skills.dutyjournal.service.DutyJournalQueryService;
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
 * Exposes the duties of an organization over REST. An admin or owner with Skills access lists the duties, reads one,
 * reads the journal of one, creates one, changes one, starts one or stops one.
 *
 * Bigger picture:
 * The way into the duty domain. Role and app access are checked before a handler runs, and the service does the work.
 * A duty sets what an agent does every day, so only a person manages one: an agent is refused, whatever its role.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/duties")
@Tag(name = "Skills | Duty Management", description = "Duties of an organization")
public class DutyController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyController.class);

    private final DutyQueryService dutyQueryService;
    private final DutyService dutyService;
    private final DutyJournalQueryService dutyJournalQueryService;
    private final LoggingService loggingService;

    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List duties",
            description = "The duties of the organization, each with its agent, its people and its repository by name. "
                    + "Paged, 25 by default and 50 at most; newest duty first, sortBy and sortDirection do not change "
                    + "the order. The goal and the version are read from the duty itself")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid token"),
            @ApiResponse(responseCode = "403", description = "Account not provisioned or not active (GEN_SEC_002), "
                    + "not a member (ORG_SEC_001), role below ADMIN (ORG_SEC_003), organization disabled "
                    + "(ORG_SEC_005), no Skills access (APP_SEC_001), or the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "422", description = "page is below 1, amount is outside 1 to 50, "
                    + "sortDirection is not asc or desc, or a parameter cannot be read as its type (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DutyListResponse>>> getDuties(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject DutyQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_LIST_REQUEST);

        Page<DutyListResponse> response = dutyQueryService.listDuties(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_LIST_COMPLETED);
        return ResponseUtil.ok(DutyControllerResponseConstant.RESPONSE_DUTIES_RETRIEVED, response);
    }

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
                    + "(ORG_SEC_005), no Skills access (APP_SEC_001), or the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Duty not found or of another organization "
                    + "(SKL_DTY_001)"),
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

    @GetMapping("/{id}/journal")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List journal of duty",
            description = "What each run of a duty of the organization saw, what it did and why. Paged, 25 by default "
                    + "and 50 at most, up to page 10000; newest entry first, sortBy and sortDirection do not change "
                    + "the order. The texts observation, action and reason are untrusted output of an agent and must "
                    + "be shown as plain text, never as HTML or Markdown")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header, or malformed duty id (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "No valid token"),
            @ApiResponse(responseCode = "403", description = "Account not provisioned or not active (GEN_SEC_002), "
                    + "not a member (ORG_SEC_001), role below ADMIN (ORG_SEC_003), organization disabled "
                    + "(ORG_SEC_005), no Skills access (APP_SEC_001), or the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Duty not found or of another organization "
                    + "(SKL_DTY_001)"),
            @ApiResponse(responseCode = "422", description = "page is outside 1 to 10000, amount is outside 1 to 50, "
                    + "sortDirection is not asc or desc, or a parameter cannot be read as its type (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DutyJournalEntryListResponse>>> getDutyJournal(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID id,
            @Valid @ModelAttribute @ParameterObject DutyJournalEntryQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_JOURNAL_REQUEST);

        Page<DutyJournalEntryListResponse> response =
                dutyJournalQueryService.listEntries(user, organizationId, id, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_JOURNAL_COMPLETED);
        return ResponseUtil.ok(DutyControllerResponseConstant.RESPONSE_DUTY_JOURNAL_RETRIEVED, response);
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
                    + "(ORG_SEC_005), no Skills access (APP_SEC_001), or the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Repository not found or of another organization "
                    + "(SKL_NF_001)"),
            @ApiResponse(responseCode = "422", description = "A field breaks its rule, named in errorValues "
                    + "(GEN_VAL_001), the agent is not an active agent of the organization (SKL_DTY_003), the named "
                    + "person is not an active person of it (SKL_DTY_004), the agent or the named person has no Skills "
                    + "access (APP_VAL_002), or the repository is archived (SKL_VAL_002)"),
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

    @PutMapping("/{id}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update duty",
            description = "Replaces everything a person may set on a duty of the organization, based on the version "
                    + "the client read. The caller becomes its approver, and its status stays")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Duty updated"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header, or malformed duty id or body (GEN_API_001), with the field in "
                    + "errorValues when an id in the body is not a UUID"),
            @ApiResponse(responseCode = "401", description = "No valid token"),
            @ApiResponse(responseCode = "403", description = "Account not provisioned or not active (GEN_SEC_002), "
                    + "not a member (ORG_SEC_001), role below ADMIN (ORG_SEC_003), organization disabled "
                    + "(ORG_SEC_005), no Skills access (APP_SEC_001), or the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Duty not found or of another organization "
                    + "(SKL_DTY_001), or new repository not found or of another organization (SKL_NF_001)"),
            @ApiResponse(responseCode = "409", description = "The change is based on an outdated version of the duty "
                    + "(SKL_DTY_002), or another change was saved at the same moment (GEN_STA_001)"),
            @ApiResponse(responseCode = "422", description = "A field breaks its rule or a required number, the "
                    + "version included, is missing, named in errorValues (GEN_VAL_001), the new agent is not an "
                    + "active agent of the organization (SKL_DTY_003), the new named person is not an active person "
                    + "of it (SKL_DTY_004), the new agent or the new named person has no Skills access (APP_VAL_002), "
                    + "or the new repository is archived (SKL_VAL_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DutyDetailResponse>> updateDuty(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID id,
            @Valid @RequestBody DutyUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_UPDATE_REQUEST);

        DutyDetailResponse response = dutyService.updateDuty(user, organizationId, id, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_UPDATE_COMPLETED);
        return ResponseUtil.ok(DutyControllerResponseConstant.RESPONSE_DUTY_UPDATED, response);
    }

    @PostMapping("/{id}/start")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Start duty",
            description = "Makes a duty of the organization ACTIVE, based on the version the client read. The caller "
                    + "becomes its approver. Starting an ACTIVE duty changes nothing, its approver included")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Duty started, or already ACTIVE"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header, or malformed duty id or body (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "No valid token"),
            @ApiResponse(responseCode = "403", description = "Account not provisioned or not active (GEN_SEC_002), "
                    + "not a member (ORG_SEC_001), role below ADMIN (ORG_SEC_003), organization disabled "
                    + "(ORG_SEC_005), no Skills access (APP_SEC_001), or the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Duty not found or of another organization "
                    + "(SKL_DTY_001), or, for a duty that is not ACTIVE yet, the organization no longer has its "
                    + "repository (SKL_NF_001)"),
            @ApiResponse(responseCode = "409", description = "The start is based on an outdated version of the duty, "
                    + "also when it is already ACTIVE (SKL_DTY_002)"),
            @ApiResponse(responseCode = "422", description = "The version is missing or null, named in errorValues "
                    + "(GEN_VAL_001), or, for a duty that is not ACTIVE yet, its agent is not an active agent of the "
                    + "organization (SKL_DTY_003), its named person is not an active person of it (SKL_DTY_004), its "
                    + "agent or its named person has no Skills access (APP_VAL_002), or its repository is archived "
                    + "(SKL_VAL_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DutyDetailResponse>> startDuty(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID id,
            @Valid @RequestBody DutyStartRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_START_REQUEST);

        DutyDetailResponse response = dutyService.startDuty(user, organizationId, id, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_START_COMPLETED);
        return ResponseUtil.ok(DutyControllerResponseConstant.RESPONSE_DUTY_STARTED, response);
    }

    @PostMapping("/{id}/stop")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Stop duty",
            description = "Makes a duty of the organization STOPPED, whatever its status is. It takes no body and no "
                    + "version, and the approver stays. The open run of the duty, queued or running, is cancelled "
                    + "too. Stopping a STOPPED duty changes nothing on the duty, but cancels a run that is still open")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Duty stopped, or already STOPPED"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header, or malformed duty id (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "No valid token"),
            @ApiResponse(responseCode = "403", description = "Account not provisioned or not active (GEN_SEC_002), "
                    + "not a member (ORG_SEC_001), role below ADMIN (ORG_SEC_003), organization disabled "
                    + "(ORG_SEC_005), no Skills access (APP_SEC_001), or the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Duty not found or of another organization "
                    + "(SKL_DTY_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DutyDetailResponse>> stopDuty(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID id) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_STOP_REQUEST);

        DutyDetailResponse response = dutyService.stopDuty(user, organizationId, id);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DutyControllerLogConstant.DUTY_STOP_COMPLETED);
        return ResponseUtil.ok(DutyControllerResponseConstant.RESPONSE_DUTY_STOPPED, response);
    }
}
