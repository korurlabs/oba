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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlOutcomeRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlStatusRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlResponse;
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
 * REST controller for the controls an organization's compliance score is computed
 * from. Members and above may read them, guests may not; only organization
 * admins may change them.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/controls")
@Tag(name = "Compliance controls", description = "Security controls that make up the organization's compliance score")
public class ComplianceControlController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlController.class);

    private final ComplianceControlService controlService;
    private final ComplianceControlQueryService controlQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the controls in display order, optionally of one status.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List controls", description = "Every control of the organization, by category (uncategorized "
            + "last), sort order and name; optionally of one status")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), not a "
                    + "member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Unknown status (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceControlResponse>>> listControls(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceControlQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_LIST_REQUEST);

        List<ComplianceControlResponse> response = controlQueryService.listControls(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_LIST_RETRIEVED, response);
    }

    /**
     * Retrieves one control of the organization by its key, case ignored.
     */
    @GetMapping("/by-key/{key}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get control by key", description = "The control with the key, such as KCTL-23; case "
            + "ignored")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), not a "
                    + "member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Control not found or of another organization "
                    + "(KAZ_NOT_020)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceControlResponse>> getControlByKey(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable String key) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_GET_BY_KEY_REQUEST);

        ComplianceControlResponse response = controlQueryService.getControlByKey(organizationId, key);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_GET_BY_KEY_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_RETRIEVED, response);
    }

    /**
     * Creates a control and recalculates the score.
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
    public ResponseEntity<CustomResponse<ComplianceControlResponse>> createControl(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceControlRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_CREATE_REQUEST);

        ComplianceControlResponse response = controlService.createControl(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_CREATE_COMPLETED);

        return ResponseUtil.created(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_CREATED, response);
    }

    /**
     * Replaces the fields of a control.
     */
    @PutMapping("/{controlId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update control", description = "Replaces the fields of a control; recalculates the "
            + "compliance score when weight, category or outcome changed; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Control not found or of another organization "
                    + "(KAZ_NOT_020)"),
            @ApiResponse(responseCode = "409", description = "Another control of the organization has this name "
                    + "(KAZ_STA_020)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceControlResponse>> updateControl(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID controlId,
            @RequestBody @Valid ComplianceControlRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_UPDATE_REQUEST);

        ComplianceControlResponse response = controlService.updateControl(user, organizationId, controlId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_UPDATED, response);
    }

    /**
     * Records a control's current outcome.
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
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceControlResponse>> setControlOutcome(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID controlId,
            @RequestBody @Valid ComplianceControlOutcomeRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_OUTCOME_REQUEST);

        ComplianceControlResponse response = controlService.setControlOutcome(user, organizationId, controlId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_OUTCOME_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_OUTCOME_UPDATED, response);
    }

    /**
     * Sets a control's workflow status.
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
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceControlResponse>> setControlStatus(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID controlId,
            @RequestBody @Valid ComplianceControlStatusRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_STATUS_REQUEST);

        ComplianceControlResponse response = controlService.setControlStatus(organizationId, controlId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceControlControllerLogConstant.CONTROL_STATUS_COMPLETED);

        return ResponseUtil.ok(ComplianceControlControllerResponseConstant.RESPONSE_CONTROL_STATUS_UPDATED, response);
    }

    /**
     * Deletes a control and recalculates the score.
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
