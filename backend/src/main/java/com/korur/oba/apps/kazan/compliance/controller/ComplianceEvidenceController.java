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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceListResponse;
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
 * Purpose:
 * Serves the evidence of an organization: proof that its controls work. One item is read with the key
 * filter of the list; there is no by-key endpoint. The files of a FILE item go through the shrine
 * attachments API with entity type EVIDENCE.
 *
 * Bigger picture:
 * Entry point of the evidence register in Kazan Compliance. Members and above may read it, guests may
 * not; only organization admins may change it. An auditor checks a control through its evidence, so
 * each item points at its source in Kazan or carries files. Writes go to {@link
 * ComplianceEvidenceService}, reads to {@link ComplianceEvidenceQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/evidence")
@Tag(name = "Compliance evidence", description = "Proof that the organization's controls work")
public class ComplianceEvidenceController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceEvidenceController.class);

    // Writes the evidence and its control links.
    private final ComplianceEvidenceService evidenceService;

    // Reads the evidence and builds its responses.
    private final ComplianceEvidenceQueryService evidenceQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the evidence, optionally filtered and sorted.
     *
     * Bigger picture:
     * Feeds the evidence register; the controlId filter gives the evidence of one control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user the reader, who sees a cited ticket's key and title only when they can see its board
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param query the optional filters and the sort
     * @return the evidence, wrapped in the standard response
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
    public ResponseEntity<CustomResponse<List<ComplianceEvidenceListResponse>>> listEvidence(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceEvidenceQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_LIST_REQUEST);

        List<ComplianceEvidenceListResponse> response = evidenceQueryService.listEvidence(user, organizationId,
                query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceEvidenceControllerResponseConstant.RESPONSE_EVIDENCE_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Reads one evidence item with its version and the IDs of the controls it proves.
     *
     * Bigger picture:
     * The edit screen of an evidence item loads this first, because the list rows carry
     * neither the version nor the control IDs, and the update must send both back. Members
     * and above may read it, like the list. The work is done by
     * {@link ComplianceEvidenceQueryService#getEvidence}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user the reader, who sees a cited ticket's key and title only when they can see its board
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param evidenceId the evidence item to read
     * @return the evidence item as a {@link ComplianceEvidenceDetailResponse}, wrapped in the standard response
     */
    @GetMapping("/{evidenceId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get evidence", description = "One evidence item with its version and controlIds, the "
            + "full sorted set an update sends back unless it edits the links")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Evidence not found, deleted or of another "
                    + "organization (KAZ_NOT_028)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceEvidenceDetailResponse>> getEvidence(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID evidenceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_GET_REQUEST);

        ComplianceEvidenceDetailResponse response = evidenceQueryService.getEvidence(user, organizationId,
                evidenceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_GET_COMPLETED);

        return ResponseUtil.ok(ComplianceEvidenceControllerResponseConstant.RESPONSE_EVIDENCE_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Creates evidence with the next number and key, collected by the caller.
     *
     * Bigger picture:
     * The source must match the type and belong to the organization, so evidence never points at another
     * tenant's data; a ticket must also be on a board the caller can see, as in Kazan.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param request the fields of the evidence
     * @return the created evidence, wrapped in the standard response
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
                    + "not match the type or is not of the organization, or a ticket on a board the caller is no "
                    + "member of (KAZ_VAL_074), or valid until before "
                    + "collected at (KAZ_VAL_075)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceEvidenceDetailResponse>> createEvidence(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceEvidenceCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_CREATE_REQUEST);

        ComplianceEvidenceDetailResponse response = evidenceService.createEvidence(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_CREATE_COMPLETED);

        return ResponseUtil.created(ComplianceEvidenceControllerResponseConstant.RESPONSE_EVIDENCE_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the fields of evidence and the full set of controls it proves.
     *
     * Bigger picture:
     * Number, key and collector never change, so audit records that cite the item stay valid. One item may
     * prove several controls; the control list travels in the same body as a full replace, described on
     * {@link ComplianceEvidenceUpdateRequest}, so the client sends what it shows. An edit based on another
     * version than the stored one is refused with 409 and the stored version, and so is DEVICE_POSTURE evidence,
     * which Kazan recorded from a device check. The work is done by {@link ComplianceEvidenceService#updateEvidence}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-22
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param evidenceId the evidence to change
     * @param request the fields of the evidence, the IDs of the controls it proves and the version they are based on
     * @return the updated evidence, wrapped in the standard response
     */
    @PutMapping("/{evidenceId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update evidence", description = "Replaces the fields of evidence, with the source rules "
            + "of a create, and the full set of controls it proves; an empty list unlinks them all and "
            + "duplicate IDs collapse; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Evidence not found or of another organization "
                    + "(KAZ_NOT_028)"),
            @ApiResponse(responseCode = "409", description = "The evidence changed since the client read it "
                    + "(KAZ_STA_034, error values carry the stored version), or it is DEVICE_POSTURE evidence, "
                    + "which Kazan recorded from a device check (KAZ_STA_044)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as a missing "
                    + "control list; KAZ_VAL_074 or KAZ_VAL_075 as on create; a control of no or another "
                    + "organization (KAZ_VAL_076)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceEvidenceDetailResponse>> updateEvidence(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID evidenceId,
            @RequestBody @Valid ComplianceEvidenceUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_UPDATE_REQUEST);

        ComplianceEvidenceDetailResponse response = evidenceService.updateEvidence(user, organizationId, evidenceId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceEvidenceControllerLogConstant.EVIDENCE_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceEvidenceControllerResponseConstant.RESPONSE_EVIDENCE_UPDATED, response);
    }

    /**
     * Purpose:
     * Soft deletes evidence.
     *
     * Bigger picture:
     * The evidence is only marked deleted; its control links and its files stay in the
     * database, and the attachment endpoints refuse its files. The number is never reused,
     * so a key cited in an audit never points at other evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param evidenceId the evidence to delete
     * @return the standard response without data
     */
    @DeleteMapping("/{evidenceId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete evidence", description = "Soft deletes evidence: it is no longer returned or counted, "
            + "its control links and attachments stay stored, and the attachment endpoints refuse its files; the "
            + "number and key are never reused; organization admins only")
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
}
