package com.korur.oba.apps.kazan.compliance.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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
import lombok.RequiredArgsConstructor;

import jakarta.validation.Valid;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceDrillControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceDrillControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillListResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDrillQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDrillService;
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
 * The drill endpoints: list, read, create, update and delete the scheduled exercises that test a risk's treatment by
 * working a playbook.
 *
 * Bigger picture:
 * Members and above read, admins write, as for the risk register; guests are refused by the access interceptor. The
 * organization comes from the X-Organization-ID header. The controller logs and delegates; every rule lives in the
 * drill services and validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/drills")
@Tag(name = "Compliance drills", description = "Scheduled exercises that test a risk's treatment by working a playbook")
public class ComplianceDrillController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDrillController.class);

    // Writes the drills.
    private final ComplianceDrillService drillService;

    // Reads the drills and builds their responses.
    private final ComplianceDrillQueryService drillQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the drills of the organization.
     *
     * Bigger picture:
     * Unpaged, by number unless sortBy says otherwise; key looks one drill up.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query          the filters and sort
     * @return the drills
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List drills", description = "Every drill of the organization with its risk and playbook "
            + "keys and its schedule, by number unless sortBy (key, title, nextDueOn) says otherwise. Optional "
            + "filters, combined: search matches the key or the title, partial and case ignored; key keeps the one "
            + "drill with exactly that key, case ignored; type, riskId and playbookId match exactly; overdue true "
            + "keeps drills due before today (UTC), false the others")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "A filter too long or malformed, or an unknown sortBy "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceDrillListResponse>>> listDrills(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceDrillQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDrillControllerLogConstant.DRILL_LIST_REQUEST);

        List<ComplianceDrillListResponse> response = drillQueryService.listDrills(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDrillControllerLogConstant.DRILL_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceDrillControllerResponseConstant.RESPONSE_DRILL_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Returns one drill with its objectives, people and version.
     *
     * Bigger picture:
     * The version is what an update sends back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param drillId        the drill ID
     * @return the drill
     */
    @GetMapping("/{drillId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get drill", description = "One drill with its scenario, risk and playbook keys, objectives "
            + "with their control keys, assignee, reviewer, schedule and version")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Drill not found, deleted or of another "
                    + "organization (KAZ_NOT_031)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceDrillDetailResponse>> getDrill(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID drillId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceDrillControllerLogConstant.DRILL_GET_REQUEST);

        ComplianceDrillDetailResponse response = drillQueryService.getDrill(organizationId, drillId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDrillControllerLogConstant.DRILL_GET_COMPLETED);

        return ResponseUtil.ok(ComplianceDrillControllerResponseConstant.RESPONSE_DRILL_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Creates a drill with the next number and the drill key prefix in force.
     *
     * Bigger picture:
     * Organization admins only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who creates it
     * @param organizationId the organization of the request
     * @param request        the fields of the drill
     * @return the stored drill, 201
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create drill", description = "Adds a drill on a risk and a playbook with 1 to 20 "
            + "objectives, an agent assignee and a person reviewer, the next number and the drill key prefix in "
            + "force (KDRL-01); organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as a blank "
                    + "title, no objectives or an interval outside 1 to 36; a risk (KAZ_VAL_082), playbook "
                    + "(KAZ_VAL_081) or control (KAZ_VAL_076) that is no live item of the organization; an assignee "
                    + "that cannot be fired (KAZ_VAL_083); a reviewer who is no active person member (KAZ_VAL_084)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceDrillDetailResponse>> createDrill(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceDrillCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDrillControllerLogConstant.DRILL_CREATE_REQUEST);

        ComplianceDrillDetailResponse response = drillService.createDrill(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDrillControllerLogConstant.DRILL_CREATE_COMPLETED);

        return ResponseUtil.created(ComplianceDrillControllerResponseConstant.RESPONSE_DRILL_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the fields of a drill.
     *
     * Bigger picture:
     * A full update based on the version the client read; organization admins only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who edits it
     * @param organizationId the organization of the request
     * @param drillId        the drill ID
     * @param request        the new state and the version read
     * @return the saved drill
     */
    @PutMapping("/{drillId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update drill", description = "Replaces every field of a drill with the rules of a "
            + "create; a null interval or due date clears it. The body carries the version read. Drill runs already "
            + "started keep their own copy of the objectives, assignee and reviewer; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Drill not found, deleted or of another "
                    + "organization (KAZ_NOT_031)"),
            @ApiResponse(responseCode = "409", description = "The drill changed since the client read it "
                    + "(KAZ_STA_037, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request, with the codes of a create"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceDrillDetailResponse>> updateDrill(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID drillId,
            @RequestBody @Valid ComplianceDrillUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDrillControllerLogConstant.DRILL_UPDATE_REQUEST);

        ComplianceDrillDetailResponse response = drillService.updateDrill(user, organizationId, drillId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDrillControllerLogConstant.DRILL_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceDrillControllerResponseConstant.RESPONSE_DRILL_UPDATED, response);
    }

    /**
     * Purpose:
     * Soft deletes a drill.
     *
     * Bigger picture:
     * The number and key are never reused; organization admins only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who deletes it
     * @param organizationId the organization of the request
     * @param drillId        the drill ID
     * @return an empty 204
     */
    @DeleteMapping("/{drillId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete drill", description = "Soft deletes a drill: it is no longer returned, and its "
            + "number and key are never reused; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Deleted"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Drill not found, deleted or of another "
                    + "organization (KAZ_NOT_031)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteDrill(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID drillId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDrillControllerLogConstant.DRILL_DELETE_REQUEST);

        drillService.deleteDrill(user, organizationId, drillId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDrillControllerLogConstant.DRILL_DELETE_COMPLETED);

        return ResponseUtil.noContent();
    }
}
