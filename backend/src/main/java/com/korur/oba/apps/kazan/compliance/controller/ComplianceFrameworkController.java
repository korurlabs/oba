package com.korur.oba.apps.kazan.compliance.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

import jakarta.validation.Valid;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceFrameworkControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceFrameworkControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceFrameworkQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceFrameworkListResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceFrameworkQueryService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Serves the compliance frameworks, such as ISO/IEC 27001, with the organization's
 * readiness for each. Read-only: frameworks are seed data that only migrations write.
 *
 * Bigger picture:
 * Entry point of the framework overview in Kazan Compliance. Members and above may
 * read the frameworks, guests may not. The readiness itself is computed by
 * {@link ComplianceFrameworkQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/frameworks")
@Tag(name = "Compliance frameworks", description = "Frameworks such as ISO/IEC 27001 and the organization's readiness")
public class ComplianceFrameworkController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceFrameworkController.class);

    // Reads the frameworks and computes their readiness.
    private final ComplianceFrameworkQueryService frameworkQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the frameworks with the organization's readiness, computed over all
     * requirements of each framework.
     *
     * Bigger picture:
     * Feeds the framework cards of the compliance overview. Filters and sorting come
     * from {@link ComplianceFrameworkQueryRequest}, so lookups by key go through the
     * same list endpoint.
     * The work is done by {@link ComplianceFrameworkQueryService#listFrameworks}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization whose readiness is computed
     * @param query the optional key, search and sort of the list
     * @return the frameworks with their readiness as {@link ComplianceFrameworkListResponse} rows, wrapped in the
     *         standard response
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List frameworks", description = "Every framework with the organization's readiness, "
            + "computed over all its requirements. Optional filters, combined: key keeps the one framework with "
            + "exactly that key, case ignored; search matches the key or the name, partial and case ignored. "
            + "sortBy key or name; default name")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), no "
                    + "access to Kazan (APP_SEC_001), not a member of it, or membership or organization disabled "
                    + "(ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Key or search too long, or a sortDirection other "
                    + "than asc or desc (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceFrameworkListResponse>>> listFrameworks(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceFrameworkQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceFrameworkControllerLogConstant.FRAMEWORK_LIST_REQUEST);

        List<ComplianceFrameworkListResponse> response = frameworkQueryService.listFrameworks(organizationId,
                query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceFrameworkControllerLogConstant.FRAMEWORK_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceFrameworkControllerResponseConstant.RESPONSE_FRAMEWORK_LIST_RETRIEVED, response);
    }
}
