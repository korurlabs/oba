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
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceEvidenceControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceEvidenceControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceControlsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceService;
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
 * REST controller for the evidence of an organization: proof that its controls
 * work. Members and above may read it, guests may not; only organization admins may
 * change it. One item is read with the key filter of the list; there is no by-key
 * endpoint. The files of a FILE item go through the shrine attachments API with
 * entity type EVIDENCE.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/evidence")
@Tag(name = "Compliance evidence", description = "Proof that the organization's controls work")
public class ComplianceEvidenceController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceEvidenceController.class);

    private final ComplianceEvidenceService evidenceService;
    private final ComplianceEvidenceQueryService evidenceQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the evidence, optionally filtered and sorted.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List evidence", description = "Every evidence item of the organization with its "
            + "controls, newest collection first unless sortBy says otherwise. Optional filters, combined: search "
            + "matches the key or the title, partial and case ignored; key keeps the one item with exactly that "
            + "key, case ignored; type; controlId keeps the evidence linked to that control")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Unknown type, malformed ID or a filter too long "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceEvidenceResponse>>> listEvidence(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceEvidenceQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_LIST_REQUEST);

        List<ComplianceEvidenceResponse> response = evidenceQueryService.listEvidence(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceEvidenceControllerResponseConstant.RESPONSE_EVIDENCE_LIST_RETRIEVED, response);
    }

    /**
     * Creates evidence with the next key, collected by the caller.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create evidence", description = "Adds evidence with the next number and the evidence key "
            + "prefix in force, collected by the caller, with exactly the source of its type; organization admins "
            + "only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), a source that does "
                    + "not match the type or is not of the organization (KAZ_VAL_074), or valid until before "
                    + "collected at (KAZ_VAL_075)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceEvidenceResponse>> createEvidence(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceEvidenceRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_CREATE_REQUEST);

        ComplianceEvidenceResponse response = evidenceService.createEvidence(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_CREATE_COMPLETED);

        return ResponseUtil.created(ComplianceEvidenceControllerResponseConstant.RESPONSE_EVIDENCE_CREATED, response);
    }

    /**
     * Replaces the fields of evidence.
     */
    @PutMapping("/{evidenceId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update evidence", description = "Replaces the fields of evidence, with the source rules "
            + "of a create; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Evidence not found or of another organization "
                    + "(KAZ_NOT_028)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), KAZ_VAL_074 or "
                    + "KAZ_VAL_075 as on create"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceEvidenceResponse>> updateEvidence(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID evidenceId,
            @RequestBody @Valid ComplianceEvidenceRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_UPDATE_REQUEST);

        ComplianceEvidenceResponse response = evidenceService.updateEvidence(user, organizationId, evidenceId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceEvidenceControllerResponseConstant.RESPONSE_EVIDENCE_UPDATED, response);
    }

    /**
     * Deletes evidence with its links and attachments.
     */
    @DeleteMapping("/{evidenceId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete evidence", description = "Removes evidence, its control links and its "
            + "attachments; the number is never reused; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Evidence not found or of another organization "
                    + "(KAZ_NOT_028)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteEvidence(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID evidenceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_DELETE_REQUEST);

        evidenceService.deleteEvidence(user, organizationId, evidenceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_DELETE_COMPLETED);

        return ResponseUtil.ok(ComplianceEvidenceControllerResponseConstant.RESPONSE_EVIDENCE_DELETED);
    }

    /**
     * Replaces the controls evidence proves.
     */
    @PutMapping("/{evidenceId}/controls")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Set evidence controls", description = "Replaces the controls the evidence proves; an "
            + "empty list unlinks them all and duplicate IDs collapse; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Evidence not found or of another organization "
                    + "(KAZ_NOT_028)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), or a control of no or "
                    + "another organization (KAZ_VAL_076)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceEvidenceResponse>> setEvidenceControls(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID evidenceId,
            @RequestBody @Valid ComplianceEvidenceControlsRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_CONTROLS_REQUEST);

        ComplianceEvidenceResponse response = evidenceService.setEvidenceControls(user, organizationId, evidenceId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_CONTROLS_COMPLETED);

        return ResponseUtil.ok(ComplianceEvidenceControllerResponseConstant.RESPONSE_EVIDENCE_CONTROLS_UPDATED,
                response);
    }
}
