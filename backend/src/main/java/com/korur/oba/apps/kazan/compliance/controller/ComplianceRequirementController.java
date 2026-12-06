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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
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
 * REST controller for the requirements of the compliance frameworks as the rows of
 * the organization's Statement of Applicability. Requirements are seed data; the
 * only write is the organization's applicability of one. Members and above may
 * read, guests may not; only organization admins may set applicability.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/requirements")
@Tag(name = "Compliance requirements", description = "Requirements of the frameworks with the organization's "
        + "applicability, derived status and linked controls")
public class ComplianceRequirementController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRequirementController.class);

    private final ComplianceRequirementQueryService requirementQueryService;
    private final ComplianceApplicabilityService applicabilityService;
    private final LoggingService loggingService;

    /**
     * Lists the requirements as rows of the Statement of Applicability.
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
    public ResponseEntity<CustomResponse<List<ComplianceRequirementResponse>>> listRequirements(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceRequirementQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRequirementControllerLogConstant.REQUIREMENT_LIST_REQUEST);

        List<ComplianceRequirementResponse> response = requirementQueryService.listRequirements(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRequirementControllerLogConstant.REQUIREMENT_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceRequirementControllerResponseConstant.RESPONSE_REQUIREMENT_LIST_RETRIEVED,
                response);
    }

    /**
     * Sets whether a requirement applies to the organization.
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
    public ResponseEntity<CustomResponse<ComplianceRequirementResponse>> setRequirementApplicability(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID requirementId,
            @RequestBody @Valid ComplianceApplicabilityRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRequirementControllerLogConstant.APPLICABILITY_REQUEST);

        ComplianceRequirementResponse response = applicabilityService.setApplicability(user, organizationId,
                requirementId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceRequirementControllerLogConstant.APPLICABILITY_COMPLETED);

        return ResponseUtil.ok(ComplianceRequirementControllerResponseConstant.RESPONSE_APPLICABILITY_UPDATED, response);
    }
}
