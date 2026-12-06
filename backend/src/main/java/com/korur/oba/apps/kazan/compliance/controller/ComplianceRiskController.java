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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskVulnerabilitiesRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskLinkService;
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
 * controls, and risks show which controls matter. Field writes go to {@link ComplianceRiskService},
 * link writes to {@link ComplianceRiskLinkService}, reads to {@link ComplianceRiskQueryService}.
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

    // Writes the risks and their assets.
    private final ComplianceRiskService riskService;

    // Reads the register and builds its responses.
    private final ComplianceRiskQueryService riskQueryService;

    // Replaces a risk's links to assets, requirements and vulnerabilities.
    private final ComplianceRiskLinkService riskLinkService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the risks, optionally filtered and sorted.
     *
     * Bigger picture:
     * Feeds the register screen, highest score first, and the risk lists of an asset, requirement or
     * vulnerability through the id filters.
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
            + "requirements, derived controls and vulnerabilities, by score descending then number unless sortBy "
            + "says otherwise. Optional filters, combined: search matches the key or the title, "
            + "partial and case ignored; key keeps the one risk with exactly that key, case ignored; status; "
            + "treatment; approval; ownerRole, exact and case ignored; assetId, requirementId and vulnerabilityId "
            + "keep the risks linked to it")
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
    public ResponseEntity<CustomResponse<List<ComplianceRiskResponse>>> listRisks(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceRiskQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_LIST_REQUEST);

        List<ComplianceRiskResponse> response = riskQueryService.listRisks(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_LIST_RETRIEVED, response);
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
            + "in force, linked to at least one asset; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), approval fields "
                    + "inconsistent (KAZ_VAL_069), acceptance without justification (KAZ_VAL_070), or an asset of "
                    + "no or another organization (KAZ_VAL_072)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskResponse>> createRisk(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceRiskCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_CREATE_REQUEST);

        ComplianceRiskResponse response = riskService.createRisk(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_CREATE_COMPLETED);

        return ResponseUtil.created(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the fields of a risk; its links stay as they are.
     *
     * Bigger picture:
     * Number and key never change, so audit records that cite the risk stay valid. The assets change only
     * through {@link #setRiskAssets}, so a text edit never drops a link. The body names the version the
     * client read, so an edit against a risk that changed since is refused instead of overwriting it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param riskId the risk to change
     * @param request the fields of the risk and the version they are based on
     * @return the updated risk with its new version, wrapped in the standard response
     */
    @PutMapping("/{riskId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update risk", description = "Replaces the fields of a risk, with the rules of a "
            + "create; the links stay. The body carries the version read; organization admins only")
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
                    + "or KAZ_VAL_069 or KAZ_VAL_070 as on create"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskResponse>> updateRisk(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID riskId,
            @RequestBody @Valid ComplianceRiskUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_UPDATE_REQUEST);

        ComplianceRiskResponse response = riskService.updateRisk(user, organizationId, riskId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_UPDATED, response);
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
            + "and its links to assets, requirements and vulnerabilities stay stored but are no longer read; the "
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

    /**
     * Purpose:
     * Replaces the assets of a risk.
     *
     * Bigger picture:
     * A risk is a scenario on at least one asset, so an empty list is refused. This is the only way to
     * change the assets of an existing risk, since {@link #updateRisk} carries no links. The body names the
     * risk version the client read, so a change against a risk that changed since is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param riskId the risk to change
     * @param request the asset IDs and the risk version they are based on
     * @return the risk with its new assets, wrapped in the standard response
     */
    @PutMapping("/{riskId}/assets")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Set risk assets", description = "Replaces the assets the risk is a scenario on; at least "
            + "one, duplicate IDs collapse; organization admins only")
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
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as no "
                    + "asset, or an asset of no or another organization (KAZ_VAL_072)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskResponse>> setRiskAssets(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID riskId,
            @RequestBody @Valid ComplianceRiskAssetsRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceRiskControllerLogConstant.RISK_ASSETS_REQUEST);

        ComplianceRiskResponse response = riskLinkService.setRiskAssets(user, organizationId, riskId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_ASSETS_COMPLETED);

        return ResponseUtil.ok(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_ASSETS_UPDATED, response);
    }

    /**
     * Purpose:
     * Replaces the links of a risk to the requirements of one framework.
     *
     * Bigger picture:
     * Links are replaced per framework, so the other frameworks keep theirs. The controls of a risk derive
     * from these requirements, so the answer carries them. The body names the risk version the client read,
     * so a change against a risk that changed since is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param riskId the risk to change
     * @param request the framework key, the requirement IDs and the risk version they are based on
     * @return the risk with its new requirements and derived controls, wrapped in the standard response
     */
    @PutMapping("/{riskId}/requirements")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Set risk requirements", description = "Replaces the risk's links to the requirements of "
            + "one framework; links to other frameworks stay, an empty list unlinks the framework and duplicate "
            + "IDs collapse. Answers the full risk, so the derived controls refresh; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Risk not found or of another organization "
                    + "(KAZ_NOT_026), or framework not found (KAZ_NOT_025)"),
            @ApiResponse(responseCode = "409", description = "The risk changed since the client read it "
                    + "(KAZ_STA_033, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), or an ID that is no "
                    + "requirement of the framework (KAZ_VAL_068)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskResponse>> setRiskRequirements(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID riskId,
            @RequestBody @Valid ComplianceRiskRequirementsRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_REQUIREMENTS_REQUEST);

        ComplianceRiskResponse response = riskLinkService.setRiskRequirements(user, organizationId, riskId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_REQUIREMENTS_COMPLETED);

        return ResponseUtil.ok(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_REQUIREMENTS_UPDATED, response);
    }

    /**
     * Purpose:
     * Replaces the vulnerabilities of a risk.
     *
     * Bigger picture:
     * Shows why a risk is likely; the assessor sets likelihood and impact, so the score stays. The body names
     * the risk version the client read, so a change against a risk that changed since is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param riskId the risk to change
     * @param request the vulnerability IDs and the risk version they are based on
     * @return the risk with its new vulnerabilities, wrapped in the standard response
     */
    @PutMapping("/{riskId}/vulnerabilities")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Set risk vulnerabilities", description = "Replaces the vulnerabilities that make the risk "
            + "more likely; an empty list unlinks them all and duplicate IDs collapse. The score is not changed; "
            + "organization admins only")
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
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), or an ID that is no "
                    + "live vulnerability of the organization (KAZ_VAL_071)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRiskResponse>> setRiskVulnerabilities(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID riskId,
            @RequestBody @Valid ComplianceRiskVulnerabilitiesRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_VULNERABILITIES_REQUEST);

        ComplianceRiskResponse response = riskLinkService.setRiskVulnerabilities(user, organizationId, riskId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRiskControllerLogConstant.RISK_VULNERABILITIES_COMPLETED);

        return ResponseUtil.ok(ComplianceRiskControllerResponseConstant.RESPONSE_RISK_VULNERABILITIES_UPDATED,
                response);
    }
}
