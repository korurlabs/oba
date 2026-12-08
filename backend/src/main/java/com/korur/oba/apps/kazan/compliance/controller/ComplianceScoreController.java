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
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceScoreControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceScoreControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceScoreTrendQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreTrendPointResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreQueryService;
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
 * Serves an organization's compliance score and its trend over the last days.
 *
 * Bigger picture:
 * Read-only entry point of the compliance overview. Members and above may read the
 * score, guests may not; the score changes only through the control endpoints of
 * {@link ComplianceControlController}. Both reads go to
 * {@link ComplianceScoreQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance")
@Tag(name = "Compliance score", description = "Live compliance score of the organization")
public class ComplianceScoreController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceScoreController.class);

    // Reads the stored score and builds the trend.
    private final ComplianceScoreQueryService complianceScoreQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the current score, its level and the breakdown per category.
     *
     * Bigger picture:
     * The headline number of the compliance overview; 0 and UNKNOWN before the first
     * scorable control. The work is done by
     * {@link ComplianceScoreQueryService#getCurrent}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization whose score is read
     * @return the current score, wrapped in the standard response
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get compliance score", description = "Current score, level and category breakdown of the "
            + "organization; 0 and UNKNOWN before the first scorable control")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), not a "
                    + "member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceScoreResponse>> getComplianceScore(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceScoreControllerLogConstant.COMPLIANCE_SCORE_GET_REQUEST);

        ComplianceScoreResponse response = complianceScoreQueryService.getCurrent(organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceScoreControllerLogConstant.COMPLIANCE_SCORE_GET_COMPLETED);

        return ResponseUtil.ok(ComplianceScoreControllerResponseConstant.RESPONSE_COMPLIANCE_SCORE_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Returns the score per business day of the window, oldest first, ending with today.
     *
     * Bigger picture:
     * Feeds the trend chart of the compliance overview; a window outside 1 to 365 days
     * is clamped, not refused. The work is done by
     * {@link ComplianceScoreQueryService#getTrend}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization whose score is read
     * @param query the window length in days
     * @return one point per business day, wrapped in the standard response
     */
    @GetMapping("/trend")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get compliance score trend", description = "Score per business day (Europe/Istanbul), "
            + "oldest first, ending with today; empty before the first scorable control")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), not a "
                    + "member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "days is not a whole number (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceScoreTrendPointResponse>>> getComplianceScoreTrend(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceScoreTrendQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceScoreControllerLogConstant.COMPLIANCE_SCORE_TREND_REQUEST);

        List<ComplianceScoreTrendPointResponse> response = complianceScoreQueryService.getTrend(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceScoreControllerLogConstant.COMPLIANCE_SCORE_TREND_COMPLETED);

        return ResponseUtil.ok(ComplianceScoreControllerResponseConstant.RESPONSE_COMPLIANCE_SCORE_TREND_RETRIEVED, response);
    }
}
