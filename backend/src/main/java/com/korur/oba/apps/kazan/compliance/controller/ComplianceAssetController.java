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
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceAssetControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceAssetControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetService;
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
 * REST controller for the asset inventory of an organization: what it protects.
 * Members and above may read it, guests may not; only organization admins may change
 * it. One asset is read with the key filter of the list; there is no by-key endpoint.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/assets")
@Tag(name = "Compliance assets", description = "The asset inventory: what the organization protects")
public class ComplianceAssetController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetController.class);

    private final ComplianceAssetService assetService;
    private final ComplianceAssetQueryService assetQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the assets, optionally narrowed by search, key, category and status.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List assets", description = "Every asset of the organization with its derived "
            + "criticality, risks and controls, by number unless sortBy says otherwise. Optional filters, "
            + "combined: search matches the key or the name, partial and case ignored; key keeps the one asset "
            + "with exactly that key, case ignored; category; status")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Unknown category or status, or a filter too long "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceAssetResponse>>> listAssets(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceAssetQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceAssetControllerLogConstant.ASSET_LIST_REQUEST);

        List<ComplianceAssetResponse> response = assetQueryService.listAssets(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceAssetControllerResponseConstant.RESPONSE_ASSET_LIST_RETRIEVED, response);
    }

    /**
     * Creates an asset with the next key.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create asset", description = "Adds an asset with the next number and the asset key "
            + "prefix in force; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), or a retirement "
                    + "reason that does not match the status (KAZ_VAL_073)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceAssetResponse>> createAsset(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceAssetRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_CREATE_REQUEST);

        ComplianceAssetResponse response = assetService.createAsset(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_CREATE_COMPLETED);

        return ResponseUtil.created(ComplianceAssetControllerResponseConstant.RESPONSE_ASSET_CREATED, response);
    }

    /**
     * Replaces the fields of an asset.
     */
    @PutMapping("/{assetId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update asset", description = "Replaces the fields of an asset; a missing status keeps "
            + "the current one; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Asset not found or of another organization "
                    + "(KAZ_NOT_027)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), or a retirement "
                    + "reason that does not match the status (KAZ_VAL_073)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceAssetResponse>> updateAsset(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID assetId,
            @RequestBody @Valid ComplianceAssetRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_UPDATE_REQUEST);

        ComplianceAssetResponse response = assetService.updateAsset(user, organizationId, assetId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceAssetControllerResponseConstant.RESPONSE_ASSET_UPDATED, response);
    }

    /**
     * Deletes an asset that no risk links to.
     */
    @DeleteMapping("/{assetId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete asset", description = "Removes an asset and its control links; refused while a "
            + "risk links to it, retire it instead. The number is never reused; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Asset not found or of another organization "
                    + "(KAZ_NOT_027)"),
            @ApiResponse(responseCode = "409", description = "Risks link to the asset (KAZ_STA_026), or it was "
                    + "discovered in Azure or GitHub (KAZ_STA_030)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteAsset(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID assetId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_DELETE_REQUEST);

        assetService.deleteAsset(user, organizationId, assetId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_DELETE_COMPLETED);

        return ResponseUtil.ok(ComplianceAssetControllerResponseConstant.RESPONSE_ASSET_DELETED);
    }
}
