package com.korur.oba.apps.kazan.compliance.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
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
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceRequirementControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceRequirementControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementListResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceApplicabilityService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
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
 * Serves the requirements of the compliance frameworks as the rows of the
 * organization's Statement of Applicability, and takes the organization's decision
 * whether a requirement applies.
 *
 * Bigger picture:
 * Requirements are seed data; the only write is the organization's applicability of
 * one. Members and above may read, guests may not; only organization admins may set
 * applicability. Reads go to {@link ComplianceRequirementQueryService}, the write to
 * {@link ComplianceApplicabilityService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/requirements")
@Tag(name = "Compliance requirements", description = "Requirements of the frameworks with the organization's "
        + "applicability, derived status and linked controls")
public class ComplianceRequirementController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRequirementController.class);

    // Reads the requirements with applicability, status and linked controls.
    private final ComplianceRequirementQueryService requirementQueryService;

    // Writes the organization's applicability decision of a requirement.
    private final ComplianceApplicabilityService applicabilityService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the requirements as rows of the Statement of Applicability, each with the
     * organization's applicability, its derived status and its linked controls.
     *
     * Bigger picture:
     * Feeds the requirement table of Kazan Compliance. The list is not paged, since a
     * framework holds about a hundred requirements; filters and sorting come from
     * {@link ComplianceRequirementQueryRequest}.
     * The work is done by {@link ComplianceRequirementQueryService#listRequirements}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization whose applicability and links are shown
     * @param query the optional framework key, key, search, applicability filter and sort
     * @return the {@link ComplianceRequirementListResponse} rows, wrapped in the standard response
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List requirements", description = "Requirements with the organization's applicability, "
            + "derived status and linked controls; not paged. Optional filters, combined: frameworkKey exact, case "
            + "ignored; key exact, case ignored; search matches the key, code, title or description, partial and case "
            + "ignored; applicable true or false. "
            + "sortBy code or title; default framework key, then code in natural order (A.5.2 before A.5.10)")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), no "
                    + "access to Kazan (APP_SEC_001), not a member of it, or membership or organization disabled "
                    + "(ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Framework key or search too long, applicable not a "
                    + "boolean, or a sortDirection other than asc or desc (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceRequirementListResponse>>> listRequirements(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceRequirementQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRequirementControllerLogConstant.REQUIREMENT_LIST_REQUEST);

        List<ComplianceRequirementListResponse> response = requirementQueryService.listRequirements(organizationId,
                query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRequirementControllerLogConstant.REQUIREMENT_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceRequirementControllerResponseConstant.RESPONSE_REQUIREMENT_LIST_RETRIEVED,
                response);
    }

    /**
     * Purpose:
     * Sets whether a requirement applies to the organization. A requirement that does
     * not apply needs a justification.
     *
     * Bigger picture:
     * The one write on requirements, kept to organization admins because the
     * Statement of Applicability is a formal ISMS record. The compliance score is not
     * touched; the returned row carries the newly derived status.
     * The work is done by {@link ComplianceApplicabilityService#setApplicability}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who records the decision
     * @param organizationId the organization the decision belongs to
     * @param requirementId the requirement the decision is about
     * @param request whether the requirement applies, and the justification
     * @return the updated requirement as a {@link ComplianceRequirementDetailResponse}, wrapped in the standard
     *         response
     */
    @PutMapping("/{requirementId}/applicability")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Set requirement applicability", description = "Sets whether the requirement applies to "
            + "the organization; a requirement that does not apply needs a justification. The compliance score is "
            + "not touched; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or organization "
                    + "disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Requirement not found (KAZ_NOT_024)"),
            @ApiResponse(responseCode = "422", description = "applicable missing or justification too long "
                    + "(GEN_VAL_001), or not applicable without a justification (KAZ_VAL_067)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceRequirementDetailResponse>> setRequirementApplicability(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID requirementId,
            @RequestBody @Valid ComplianceApplicabilityUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRequirementControllerLogConstant.APPLICABILITY_REQUEST);

        ComplianceRequirementDetailResponse response = applicabilityService.setApplicability(user, organizationId,
                requirementId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRequirementControllerLogConstant.APPLICABILITY_COMPLETED);

        return ResponseUtil.ok(ComplianceRequirementControllerResponseConstant.RESPONSE_APPLICABILITY_UPDATED, response);
    }
}
