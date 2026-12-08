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
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceControlControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceControlControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlOutcomeUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlStatusUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlListResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlService;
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
 * Serves the security controls an organization's compliance score is computed from,
 * and their links to the requirements of the compliance frameworks.
 *
 * Bigger picture:
 * Entry point of the control register in Kazan Compliance. Members and above may read
 * the controls, guests may not; only organization admins may change them. Writes go to
 * {@link ComplianceControlService}, reads to {@link ComplianceControlQueryService}. A
 * control's requirement links are part of its update body, so fields and links change
 * in one write with one version check.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/controls")
@Tag(name = "Compliance controls", description = "Security controls that make up the organization's compliance score")
public class ComplianceControlController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlController.class);

    // Writes controls and recalculates the score when a write moves it.
    private final ComplianceControlService controlService;

    // Reads the controls of the organization.
    private final ComplianceControlQueryService controlQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the controls in display order, by category with uncategorized last, then
     * number, optionally narrowed by status, key and search.
     *
     * Bigger picture:
     * Feeds the control register. Filters come from
     * {@link ComplianceControlQueryRequest}, so lookups by key go through this list.
     * The work is done by {@link ComplianceControlQueryService#listControls}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization the controls belong to
     * @param query the optional status, key and search
     * @return the controls as {@link ComplianceControlListResponse} rows, wrapped in the standard response
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List controls", description = "Every control of the organization, by category (uncategorized "
            + "last), then number. Optional filters, combined: status; key keeps the one control with "
            + "exactly that key, case ignored; search matches the key or the name, partial and case ignored")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), not a "
                    + "member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Unknown status, or key or search too long "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceControlListResponse>>> listControls(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceControlQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_LIST_REQUEST);

        List<ComplianceControlListResponse> response = controlQueryService.listControls(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Reads one control with its version and the IDs of every requirement it serves.
     *
     * Bigger picture:
     * The edit screen of a control loads this first, because the list rows carry neither
     * the version nor the requirement IDs, and the update must send both back. Members and
     * above may read it, like the list. The work is done by
     * {@link ComplianceControlQueryService#getControl}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization the controls belong to
     * @param controlId the control to read
     * @return the control as a {@link ComplianceControlDetailResponse}, wrapped in the standard response
     */
    @GetMapping("/{controlId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get control", description = "One control with its version and requirementIds, the full "
            + "sorted set over every framework, which an update sends back unless it edits the links")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), not a "
                    + "member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Control not found or of another organization "
                    + "(KAZ_NOT_020)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceControlDetailResponse>> getControl(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID controlId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_GET_REQUEST);

        ComplianceControlDetailResponse response = controlQueryService.getControl(organizationId, controlId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_GET_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Creates a control with the next number and the key prefix in force, and
     * recalculates the compliance score.
     *
     * Bigger picture:
     * A new control changes the weight the score is computed over, so the score is
     * recalculated in the same request; organization admins only.
     * The work is done by {@link ComplianceControlService#createControl}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization the controls belong to
     * @param request the fields of the new control
     * @return the created control as a {@link ComplianceControlDetailResponse}, wrapped in the standard response
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create control", description = "Adds a control with the next number and the key prefix "
            + "in force, and recalculates the compliance score; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "409", description = "The organization already has a control with this name "
                    + "(KAZ_STA_020)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceControlDetailResponse>> createControl(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceControlCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_CREATE_REQUEST);

        ComplianceControlDetailResponse response = controlService.createControl(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_CREATE_COMPLETED);

        return ResponseUtil.created(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the fields of a control, its requirement links and the full set of assets it
     * protects against the version the client read.
     *
     * Bigger picture:
     * The score is recalculated only when weight, category or outcome changed, since
     * the other fields and the asset links do not take part in it; organization admins
     * only. The requirement IDs are the control's full set over every framework, and the
     * asset IDs the full set of assets it protects; both travel in the same body as full
     * replaces, described on {@link ComplianceControlUpdateRequest}, and an empty list
     * unlinks all. One write is checked against one version: a control that changed since
     * the client read it is refused with 409 and its stored version. The work is done by
     * {@link ComplianceControlService#updateControl}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization the controls belong to
     * @param controlId the control to change
     * @param request the new fields, the full sets of requirement and asset IDs and the version they are based on
     * @return the updated control as a {@link ComplianceControlDetailResponse}, wrapped in the standard response
     */
    @PutMapping("/{controlId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update control", description = "Replaces the fields of a control, its links to "
            + "requirements and the full set of assets it protects; requirementIds is the full set over every "
            + "framework, assetIds the full set of assets, an empty list unlinks all and duplicate IDs collapse. "
            + "Recalculates the compliance score when weight, category or outcome changed; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Control not found or of another organization "
                    + "(KAZ_NOT_020)"),
            @ApiResponse(responseCode = "409", description = "Another control of the organization has this name "
                    + "(KAZ_STA_020), or the control changed since the client read it (KAZ_STA_031, error values "
                    + "carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as a missing "
                    + "requirement or asset list, a requirement ID that names no requirement (KAZ_VAL_068, error "
                    + "values name the IDs), an asset of no or another organization (KAZ_VAL_072), or an asset outside "
                    + "the inventory (KAZ_VAL_080)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceControlDetailResponse>> updateControl(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID controlId,
            @RequestBody @Valid ComplianceControlUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_UPDATE_REQUEST);

        ComplianceControlDetailResponse response = controlService.updateControl(user, organizationId, controlId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_UPDATED, response);
    }

    /**
     * Purpose:
     * Records a control's current outcome and sets the status it implies.
     *
     * Bigger picture:
     * The outcome is what the score counts, so a changed outcome recalculates the
     * score; organization admins only. A control that changed since the client read
     * it is refused with 409 and its stored version.
     * The work is done by {@link ComplianceControlService#setControlOutcome}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization the controls belong to
     * @param controlId the control to change
     * @param request the new outcome and the version it is based on
     * @return the updated control as a {@link ComplianceControlDetailResponse}, wrapped in the standard response
     */
    @PutMapping("/{controlId}/outcome")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Set control outcome", description = "Records the outcome, sets the status it implies and "
            + "recalculates the compliance score when the outcome changed; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Control not found or of another organization "
                    + "(KAZ_NOT_020)"),
            @ApiResponse(responseCode = "409", description = "The control changed since the client read it "
                    + "(KAZ_STA_031, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceControlDetailResponse>> setControlOutcome(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID controlId,
            @RequestBody @Valid ComplianceControlOutcomeUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_OUTCOME_REQUEST);

        ComplianceControlDetailResponse response = controlService.setControlOutcome(user, organizationId, controlId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_OUTCOME_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_OUTCOME_UPDATED, response);
    }

    /**
     * Purpose:
     * Sets a control's workflow status.
     *
     * Bigger picture:
     * The status tracks the work on a control and never changes the compliance score;
     * organization admins only. A control that changed since the client read it is
     * refused with 409 and its stored version.
     * The work is done by {@link ComplianceControlService#setControlStatus}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization the controls belong to
     * @param controlId the control to change
     * @param request the new status and the version it is based on
     * @return the updated control as a {@link ComplianceControlDetailResponse}, wrapped in the standard response
     */
    @PutMapping("/{controlId}/status")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Set control status", description = "Sets the workflow status, which never changes the "
            + "compliance score; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Control not found or of another organization "
                    + "(KAZ_NOT_020)"),
            @ApiResponse(responseCode = "409", description = "The control changed since the client read it "
                    + "(KAZ_STA_031, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceControlDetailResponse>> setControlStatus(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID controlId,
            @RequestBody @Valid ComplianceControlStatusUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_STATUS_REQUEST);

        ComplianceControlDetailResponse response = controlService.setControlStatus(organizationId, controlId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_STATUS_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_STATUS_UPDATED, response);
    }

    /**
     * Purpose:
     * Deletes a control and recalculates the compliance score.
     *
     * Bigger picture:
     * Removing a control changes the weight the score is computed over, and its
     * requirement links go with it; organization admins only.
     * The work is done by {@link ComplianceControlService#deleteControl}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization the controls belong to
     * @param controlId the control to delete
     * @return an empty body, wrapped in the standard response
     */
    @DeleteMapping("/{controlId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete control", description = "Removes a control and recalculates the compliance score; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Control not found or of another organization "
                    + "(KAZ_NOT_020)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteControl(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID controlId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_DELETE_REQUEST);

        controlService.deleteControl(user, organizationId, controlId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_DELETE_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_DELETED);
    }
}
