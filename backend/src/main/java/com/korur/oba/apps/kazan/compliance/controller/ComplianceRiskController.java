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
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceRiskControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceRiskControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskApprovalCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskReviewCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskService;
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
 * Serves the risk register of an organization: what can go wrong with its assets. One risk is read
 * with the key filter of the list; there is no by-key endpoint.
 *
 * Bigger picture:
 * Entry point of the risk register in Kazan Compliance. Members and above may read it, guests may not;
 * only organization admins may change it. Risks never enter the compliance score: the score counts
 * controls, and risks show which controls matter. Writes, links included, go to
 * {@link ComplianceRiskService}, reads to {@link ComplianceRiskQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/risks")
@Tag(name = "Compliance risks", description = "The risk register: what can go wrong with the organization's assets")
public class ComplianceRiskController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskController.class);

    // Writes the risks together with their links to assets, controls and vulnerabilities.
    private final ComplianceRiskService riskService;

    // Reads the register and builds its responses.
    private final ComplianceRiskQueryService riskQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the risks, optionally filtered and sorted.
     *
     * Bigger picture:
     * Feeds the register screen, highest score first, and the risk lists of an asset, control,
     * requirement or vulnerability through the id filters. A requirement keeps the risks with a
     * linked control that meets it, since a risk's requirements follow from its controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param query the optional filters and the sort
     * @return the risks, wrapped in the standard response
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List risks", description = "Every risk of the organization with its level, assets, "
            + "controls, the requirements those controls meet and vulnerabilities, by score descending then number "
            + "unless sortBy says otherwise. Optional filters, combined: search matches the key or the title, "
            + "partial and case ignored; key keeps the one risk with exactly that key, case ignored; status; "
            + "treatment; approval; ownerId keeps the risks that member owns; assetId, controlId and vulnerabilityId "
            + "keep the risks linked to it; requirementId keeps the risks with a linked control that meets it; "
            + "reviewOverdue true keeps the risks whose nextReviewOn is null or before today (Istanbul business "
            + "day), false the others. Each row carries reviewOverdue by the same rule")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Unknown enum value, malformed ID or a filter too "
                    + "long (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceRiskListResponse>>> listRisks(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceRiskQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_LIST_REQUEST);

        List<ComplianceRiskListResponse> response = riskQueryService.listRisks(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Reads one risk with its version and the IDs of its assets, controls and
     * vulnerabilities.
     *
     * Bigger picture:
     * The edit screen of a risk loads this first, because the list rows carry neither the
     * version nor the link IDs, and the update must send all of them back. Members and
     * above may read it, like the list. The work is done by
     * {@link ComplianceRiskQueryService#getRisk}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param riskId the risk to read
     * @return the risk as a {@link ComplianceRiskDetailResponse}, wrapped in the standard response
     */
    @GetMapping("/{riskId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get risk", description = "One risk with its version and assetIds, controlIds "
            + "and vulnerabilityIds, the full sorted sets an update sends back unless it edits the links")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Risk not found, deleted or of another "
                    + "organization (KAZ_NOT_026)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskDetailResponse>> getRisk(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID riskId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_GET_REQUEST);

        ComplianceRiskDetailResponse response = riskQueryService.getRisk(organizationId, riskId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_GET_COMPLETED);

        return ResponseUtil.ok(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Creates a risk with the next number and key, linked to its assets.
     *
     * Bigger picture:
     * A risk is a scenario on at least one asset, so the assets come with the create.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param request the fields and assets of the risk
     * @return the created risk, wrapped in the standard response
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create risk", description = "Adds a risk with the next number and the risk key prefix "
            + "in force, linked to at least one asset. A new risk is a DRAFT: only its owner approves it; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), acceptance "
                    + "without justification (KAZ_VAL_070), an asset of "
                    + "no or another organization (KAZ_VAL_072), or an asset outside the inventory (KAZ_VAL_080)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskDetailResponse>> createRisk(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceRiskCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_CREATE_REQUEST);

        ComplianceRiskDetailResponse response = riskService.createRisk(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_CREATE_COMPLETED);

        return ResponseUtil.created(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the fields of a risk and its full sets of assets, controls and vulnerabilities.
     *
     * Bigger picture:
     * Number and key never change, so audit records that cite the risk stay valid. The links travel in
     * the same body as the fields, as full replaces described on {@link ComplianceRiskUpdateRequest}, so
     * one write is checked against one version: an edit against a risk that changed since is refused
     * instead of overwriting it. The work is done by {@link ComplianceRiskService#updateRisk}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param riskId the risk to change
     * @param request the fields and link sets of the risk and the version they are based on
     * @return the updated risk with its new version, wrapped in the standard response
     */
    @PutMapping("/{riskId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update risk", description = "Replaces the fields of a risk, with the rules of a "
            + "create, and its full sets of assets (at least one), controls and vulnerabilities; an empty "
            + "control or vulnerability list unlinks them all and duplicate IDs collapse. The body carries "
            + "the version read. A change to the rating, the treatment, the treatment plan, the residual level "
            + "or the owner moves an APPROVED risk back to IN_REVIEW; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Risk not found or of another organization "
                    + "(KAZ_NOT_026)"),
            @ApiResponse(responseCode = "409", description = "The risk changed since the client read it "
                    + "(KAZ_STA_033, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as no version, "
                    + "a missing link list or no asset; KAZ_VAL_070 as on create; an asset of no or "
                    + "another organization (KAZ_VAL_072), an asset outside the inventory (KAZ_VAL_080), an ID that is "
                    + "no control of the organization (KAZ_VAL_076, error values name the controlIds) or no live "
                    + "vulnerability of the organization (KAZ_VAL_071)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskDetailResponse>> updateRisk(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID riskId,
            @RequestBody @Valid ComplianceRiskUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_UPDATE_REQUEST);

        ComplianceRiskDetailResponse response = riskService.updateRisk(user, organizationId, riskId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_UPDATED, response);
    }

    /**
     * Purpose:
     * Records a reassessment of a risk and applies its review days to the risk.
     *
     * Bigger picture:
     * ISO/IEC 27001 8.2 asks for reassessment at planned intervals. A review is append-only, CHANGED or NO_CHANGE,
     * and sets the risk's last and next review days; only the risk owner approves, with {@link #approveRisk}. It is
     * checked against the risk's version like an edit. The work is done by {@link ComplianceRiskService#reviewRisk}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-17
     * @param user the admin who records the review
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param riskId the reviewed risk
     * @param request the review and the risk version it is based on
     * @return the reviewed risk with its new version and review history, wrapped in the standard response
     */
    @PostMapping("/{riskId}/reviews")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Review risk", description = "Records a review of a risk: reviewedOn, outcome, note, "
            + "reviewerIds (empty means the caller) and nextReviewOn, with the risk version read. Sets the risk's "
            + "lastReviewedOn and nextReviewOn and keeps its approval. The outcome is CHANGED or NO_CHANGE: only "
            + "the risk owner approves, with POST /{riskId}/approval. Reviews are never changed or deleted; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Risk not found or of another organization "
                    + "(KAZ_NOT_026)"),
            @ApiResponse(responseCode = "409", description = "The risk changed since the client read it "
                    + "(KAZ_STA_033, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as no version, "
                    + "a blank note or more than 10 reviewers; an outcome APPROVED or RESIDUAL_ACCEPTED "
                    + "(KAZ_VAL_109, error values name the outcome); a review day in the future (KAZ_VAL_097); a next "
                    + "review not after the review day or more than 24 months after it (KAZ_VAL_098); a reviewer "
                    + "who is no active member of the organization (KAZ_VAL_099, error values name the reviewerIds)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskDetailResponse>> reviewRisk(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID riskId,
            @RequestBody @Valid ComplianceRiskReviewCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_REVIEW_REQUEST);

        ComplianceRiskDetailResponse response = riskService.reviewRisk(user, organizationId, riskId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_REVIEW_COMPLETED);

        return ResponseUtil.created(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_REVIEWED, response);
    }

    /**
     * Purpose:
     * Records the risk owner's approval of a risk.
     *
     * Bigger picture:
     * ISO/IEC 27001 6.1.3 f) asks for the risk owner's approval of the treatment plan and acceptance of the residual
     * risk. Any member may call it, but only the risk's owner is let through, so the approval is always the owner's
     * own; an administrator who does not own the risk is refused. It is checked against the risk's version like an
     * edit. The work is done by {@link ComplianceRiskService#approveRisk}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param user the member who approves, who must own the risk
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param riskId the risk to approve
     * @param request the next review, an optional note and the risk version the approval is based on
     * @return the approved risk with its new version and review history, wrapped in the standard response
     */
    @PostMapping("/{riskId}/approval")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Approve risk", description = "The risk owner approves the risk's treatment plan and "
            + "accepts its residual risk: the risk becomes APPROVED today (Istanbul business day) with the caller "
            + "as approver, an APPROVED review by the owner is added to its history, and its lastReviewedOn and "
            + "nextReviewOn follow. Approving an approved risk again is allowed. The body carries nextReviewOn, an "
            + "optional note and the version read; only the risk owner")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not the owner of the risk (KAZ_SEC_015, error values "
                    + "name the riskId), no access to Kazan (APP_SEC_001), not a member of the organization, or "
                    + "membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Risk not found or of another organization "
                    + "(KAZ_NOT_026)"),
            @ApiResponse(responseCode = "409", description = "The risk changed since the client read it "
                    + "(KAZ_STA_033, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as no version, no "
                    + "nextReviewOn or a note over 2000 characters; an owner who is an internal auditor "
                    + "(KAZ_VAL_102); a next review not after today or more than 24 months after it (KAZ_VAL_098)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskDetailResponse>> approveRisk(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID riskId,
            @RequestBody @Valid ComplianceRiskApprovalCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_APPROVE_REQUEST);

        ComplianceRiskDetailResponse response = riskService.approveRisk(user, organizationId, riskId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_APPROVE_COMPLETED);

        return ResponseUtil.created(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_APPROVED, response);
    }

    /**
     * Purpose:
     * Soft deletes a risk.
     *
     * Bigger picture:
     * The risk is only marked deleted and its links stay in the database unread, so the
     * register's history stays complete. The number is never reused, so a key cited in an
     * audit never points at another risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param riskId the risk to delete
     * @return the standard response without data
     */
    @DeleteMapping("/{riskId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete risk", description = "Soft deletes a risk: it is no longer returned or counted, "
            + "and its links to assets, controls and vulnerabilities stay stored but are no longer read; the "
            + "number and key are never reused; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Risk not found or of another organization "
                    + "(KAZ_NOT_026)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteRisk(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID riskId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_DELETE_REQUEST);

        riskService.deleteRisk(user, organizationId, riskId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_DELETE_COMPLETED);

        return ResponseUtil.ok(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_DELETED);
    }
}
