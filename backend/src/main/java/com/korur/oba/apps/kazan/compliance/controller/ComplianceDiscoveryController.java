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
import lombok.RequiredArgsConstructor;

import jakarta.validation.Valid;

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
 * REST controller for compliance asset discovery: the review of finds and the sync of the Azure
 * and GitHub sources. Members read the sync state; only organization admins review or sync.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance")
@Tag(name = "Compliance discovery", description = "Assets found in Azure and GitHub, their review and sync")
public class ComplianceDiscoveryController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDiscoveryController.class);

    private final ComplianceAssetReviewService reviewService;
    private final ComplianceDiscoveryQueryService discoveryQueryService;
    private final ComplianceDiscoverySyncService discoverySyncService;
    private final LoggingService loggingService;

    /**
     * Reviews one or more discovered assets, all or nothing.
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
                    + "role or C/I/A (KAZ_VAL_077), a parent that is not keyed, active and unlinked (KAZ_VAL_078), "
                    + "or IGNORED without a reason (KAZ_VAL_079)"),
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
     * Lists the sync state of each available source.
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
     * Syncs every available source now.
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
