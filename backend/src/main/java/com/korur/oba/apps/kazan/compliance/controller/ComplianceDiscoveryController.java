package com.korur.oba.apps.kazan.compliance.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceDiscoveryControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceDiscoveryControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetReviewService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoverySyncService;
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
 * Serves compliance asset discovery: the review of finds and the sync of the Azure and GitHub sources.
 *
 * Bigger picture:
 * Discovery fills the asset inventory from what the organization runs, so the register does not depend on someone
 * remembering every cluster and repository. A find stays outside the inventory until an admin reviews it. Members
 * read the sync state; only organization admins review or sync. Reviews go to {@link ComplianceAssetReviewService},
 * the state to {@link ComplianceDiscoveryQueryService} and the sync to {@link ComplianceDiscoverySyncService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance")
@Tag(name = "Compliance discovery", description = "Assets found in Azure and GitHub, their review and sync")
public class ComplianceDiscoveryController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDiscoveryController.class);

    // Moves finds into the inventory, under another asset, to ignored or back to review.
    private final ComplianceAssetReviewService reviewService;

    // Reads the sync state of each source.
    private final ComplianceDiscoveryQueryService discoveryQueryService;

    // Runs a manual sync of every source.
    private final ComplianceDiscoverySyncService discoverySyncService;

    // Records the start and end of each request.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Reviews one or more discovered assets, all or nothing.
     *
     * Bigger picture:
     * The review decides what of the discovered estate the risk assessment covers. Each asset carries the version
     * the reviewer read, so a find changed by a sync or another admin in between is refused instead of being
     * overwritten. The work is done by {@link ComplianceAssetReviewService#reviewAssets}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user           the admin who reviews
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param request        the assets with their versions and the review decision
     * @return the reviewed assets as list rows, wrapped in the standard response
     */
    @PutMapping("/assets/review")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Review discovered assets", description = "Moves 1 to 200 discovered assets to "
            + "IN_SCOPE (next key, needs owner role and C/I/A), LINKED (part of a keyed active asset), IGNORED "
            + "(needs a reason) or back to NEW, all or nothing; each asset carries the version it was read at; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, or "
                    + "IGNORED without a reason"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "An ID that is not a discovered asset of the "
                    + "organization (KAZ_NOT_029), or a parent of another organization (KAZ_NOT_027)"),
            @ApiResponse(responseCode = "409", description = "An asset changed since the reviewer read it "
                    + "(KAZ_STA_032, error values carry its ID and stored version), or risks link to an asset being "
                    + "linked, ignored or set back to NEW (KAZ_STA_028)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as an asset "
                    + "without its version, IN_SCOPE without owner "
                    + "or C/I/A (KAZ_VAL_077), an owner who is no active member (KAZ_VAL_105), a parent that is not "
                    + "keyed, active and unlinked (KAZ_VAL_078), or IGNORED without a reason (KAZ_VAL_079)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceAssetListResponse>>> reviewAssets(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceAssetReviewUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceDiscoveryControllerLogConstant.REVIEW_REQUEST);

        List<ComplianceAssetListResponse> response = reviewService.reviewAssets(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDiscoveryControllerLogConstant.REVIEW_COMPLETED);

        return ResponseUtil.ok(ComplianceDiscoveryControllerResponseConstant.RESPONSE_ASSETS_REVIEWED, response);
    }

    /**
     * Purpose:
     * Lists the sync state of each available source.
     *
     * Bigger picture:
     * Shows the admin when each source last ran, whether it failed and how many finds wait for review or were not
     * seen. Members and above may read it. The work is done by {@link ComplianceDiscoveryQueryService#listSources}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @return one state per source set up, wrapped in the standard response
     */
    @GetMapping("/discovery/sources")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List discovery sources", description = "The sync state of each source set up for the "
            + "organization, with the finds waiting for review and the finds missing")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceDiscoverySourceResponse>>> listSources(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDiscoveryControllerLogConstant.SOURCES_REQUEST);

        List<ComplianceDiscoverySourceResponse> response = discoveryQueryService.listSources(organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceDiscoveryControllerLogConstant.SOURCES_COMPLETED);

        return ResponseUtil.ok(ComplianceDiscoveryControllerResponseConstant.RESPONSE_SOURCES_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Syncs every available source now.
     *
     * Bigger picture:
     * Lets an admin see a change at a provider without waiting for the daily run. A source that another run holds
     * is reported as running; when every source is running, the answer is a 409. When every source finished a run
     * less than five minutes ago, the answer is a 429 with Retry-After, so a loop of requests cannot spend the
     * provider quotas. The work is done by {@link ComplianceDiscoverySyncService#syncNow}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @return the state of each source after the run, wrapped in the standard response
     */
    @PostMapping("/discovery/sync")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Sync discovery now", description = "Reads every source set up for the organization "
            + "now and returns their states; a source already running is reported as running. Organization "
            + "admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "409", description = "Every source is already running (KAZ_STA_029)"),
            @ApiResponse(responseCode = "429", description = "Every source finished a run less than 5 minutes "
                    + "ago (GEN_API_004); the Retry-After header gives the seconds to wait"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceDiscoverySourceResponse>>> syncNow(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceDiscoveryControllerLogConstant.SYNC_REQUEST);

        List<ComplianceDiscoverySourceResponse> response = discoverySyncService.syncNow(organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceDiscoveryControllerLogConstant.SYNC_COMPLETED);

        return ResponseUtil.ok(ComplianceDiscoveryControllerResponseConstant.RESPONSE_SYNCED, response);
    }
}
