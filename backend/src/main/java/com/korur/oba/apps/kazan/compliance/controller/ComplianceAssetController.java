package com.korur.oba.apps.kazan.compliance.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSupplierResponse;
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
 * Purpose:
 * Serves the asset inventory of an organization: what it protects. One asset is read with the key
 * filter of the list; there is no by-key endpoint.
 *
 * Bigger picture:
 * Entry point of the asset inventory in Kazan Compliance. Members and above may read it, guests may
 * not; only organization admins may change it. Risks are scenarios on these assets and controls
 * protect them, so the inventory is what ties the risk register to the control register. Writes go to
 * {@link ComplianceAssetService}, reads to {@link ComplianceAssetQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/assets")
@Tag(name = "Compliance assets", description = "The asset inventory: what the organization protects")
public class ComplianceAssetController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetController.class);

    // Writes the assets of the inventory.
    private final ComplianceAssetService assetService;

    // Reads the inventory and builds its responses.
    private final ComplianceAssetQueryService assetQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists one page of the assets, optionally narrowed by search, key, category and status.
     *
     * Bigger picture:
     * Feeds the inventory screen, and the asset pickers of risks and controls. Paged, since
     * a discovery sync can bring hundreds of assets; the pagination block of the response
     * carries the total.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param query the page, the optional filters and the sort
     * @return the page of assets, wrapped in the standard response with its pagination
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List assets", description = "One page of the organization's assets with their derived "
            + "criticality, risks, controls, missing flag and part counts, by number unless sortBy says otherwise. "
            + "page starts at 1, amount is 1 to 50 (25 when absent). Optional filters, combined: search matches the "
            + "key, the name, the resource name or the external id, partial and case ignored; key keeps the one "
            + "asset with exactly that key, case ignored; category; status; source; discoveryStatus; resourceType; "
            + "inventory=true keeps only the inventory (source MANUAL, or discovery status IN_SCOPE), false or "
            + "absent keeps every asset; externalId, exact and case ignored; partOfAssetId keeps the parts of that "
            + "asset; ownerId keeps the assets that member owns; supplierId keeps the assets that Otak supplier "
            + "provides; hasSupplier=true keeps the assets that name a supplier, false the ones that name none; "
            + "missing=true keeps the finds last seen before the last successful sync of their source, "
            + "missing=false every other asset. sortBy is one of key (sorts by number), name, category, status, "
            + "updatedAt, source, discoveryStatus, resourceType, firstSeenAt, lastSeenAt")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Page below 1, amount outside 1 to 50, unknown "
                    + "category or status, or a filter too long (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceAssetListResponse>>> listAssets(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ComplianceAssetQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ComplianceAssetControllerLogConstant.ASSET_LIST_REQUEST);

        Page<ComplianceAssetListResponse> response = assetQueryService.listAssets(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_LIST_COMPLETED);

        return ResponseUtil.ok(ComplianceAssetControllerResponseConstant.RESPONSE_ASSET_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Lists the Otak suppliers an asset may name, by name.
     *
     * Bigger picture:
     * Feeds the supplier picker of the asset form. The handler sits in Kazan, so Kazan access is enough and an
     * admin without Otak access still picks a supplier. The work is done by
     * {@link ComplianceAssetQueryService#listSupplierCandidates}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @return the suppliers, wrapped in the standard response
     */
    @GetMapping("/supplier-candidates")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List asset supplier candidates", description = "Every supplier relation of the "
            + "organization in Otak, by name with case ignored and then by id, unpaged. These are the suppliers an "
            + "asset's supplierId may name; Otak access is not needed")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ComplianceAssetSupplierResponse>>> listSupplierCandidates(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.SUPPLIER_CANDIDATES_REQUEST);

        List<ComplianceAssetSupplierResponse> response = assetQueryService.listSupplierCandidates(organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.SUPPLIER_CANDIDATES_COMPLETED);

        return ResponseUtil.ok(ComplianceAssetControllerResponseConstant.RESPONSE_SUPPLIER_CANDIDATES_RETRIEVED,
                response);
    }

    /**
     * Purpose:
     * Reads one asset with its criticality, risks, controls and version.
     *
     * Bigger picture:
     * The edit screen of an asset loads this first, because the list rows carry no
     * version and the update must send it back. Members and above may read it, like the
     * list. The work is done by {@link ComplianceAssetQueryService#getAsset}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param assetId the asset to read
     * @return the asset as a {@link ComplianceAssetDetailResponse}, wrapped in the standard response
     */
    @GetMapping("/{assetId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get asset", description = "One asset with its derived criticality, risks, controls "
            + "and version, which an update sends back")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Asset not found or of another organization "
                    + "(KAZ_NOT_027)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceAssetDetailResponse>> getAsset(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID assetId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_GET_REQUEST);

        ComplianceAssetDetailResponse response = assetQueryService.getAsset(organizationId, assetId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_GET_COMPLETED);

        return ResponseUtil.ok(ComplianceAssetControllerResponseConstant.RESPONSE_ASSET_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Creates an asset with the next number and key.
     *
     * Bigger picture:
     * The key prefix comes from the compliance setting, so the organization chooses how its assets are
     * labelled.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param request the fields of the asset
     * @return the created asset, wrapped in the standard response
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
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), a retirement "
                    + "reason that does not match the status (KAZ_VAL_073), an owner who is no active member "
                    + "(KAZ_VAL_105), or a supplier that is no supplier relation in Otak (KAZ_VAL_110)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceAssetDetailResponse>> createAsset(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceAssetCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_CREATE_REQUEST);

        ComplianceAssetDetailResponse response = assetService.createAsset(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_CREATE_COMPLETED);

        return ResponseUtil.created(ComplianceAssetControllerResponseConstant.RESPONSE_ASSET_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the fields of an asset.
     *
     * Bigger picture:
     * Number and key never change, so audit records that cite the asset stay valid. The body names the
     * version the client read, so an edit against an asset that changed since, a status change included, is
     * refused instead of overwriting it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param assetId the asset to change
     * @param request the fields of the asset and the version they are based on
     * @return the updated asset with its new version, wrapped in the standard response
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
            @ApiResponse(responseCode = "409", description = "The asset changed since the client read it "
                    + "(KAZ_STA_032, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as no version, "
                    + "a retirement reason that does not match the status (KAZ_VAL_073), an owner who is no "
                    + "active member (KAZ_VAL_105), or a supplier that is no supplier relation in Otak (KAZ_VAL_110)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceAssetDetailResponse>> updateAsset(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID assetId,
            @RequestBody @Valid ComplianceAssetUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_UPDATE_REQUEST);

        ComplianceAssetDetailResponse response = assetService.updateAsset(user, organizationId, assetId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceAssetControllerLogConstant.ASSET_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceAssetControllerResponseConstant.RESPONSE_ASSET_UPDATED, response);
    }

    /**
     * Purpose:
     * Deletes an asset that no risk links to.
     *
     * Bigger picture:
     * A risk needs at least one asset, so a linked asset is refused with 409 and can be retired instead.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param assetId the asset to delete
     * @return the standard response without data
     */
    @DeleteMapping("/{assetId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete asset", description = "Removes an asset and its control links; refused while a "
            + "risk links to it or a backup source follows it, retire it instead. The number is never reused; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Asset not found or of another organization "
                    + "(KAZ_NOT_027)"),
            @ApiResponse(responseCode = "409", description = "Risks link to the asset (KAZ_STA_026), a backup "
                    + "source follows it (KAZ_STA_038, with the source names in backupSourceNames), or it was "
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
