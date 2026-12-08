package com.korur.oba.apps.kazan.backup.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
import com.korur.oba.apps.kazan.backup.constant.controller.BackupSourceControllerLogConstant;
import com.korur.oba.apps.kazan.backup.constant.controller.BackupSourceControllerResponseConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceDetailResponse;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceListResponse;
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceSyncService;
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
 * REST controller for the resources whose backups an organization follows: PostgreSQL servers and the storage
 * accounts an Azure Backup vault backs up. Members and above may read them, guests may not; only organization
 * admins may add, sync or remove them. Everything is read from Azure; Oba never changes a backup.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/backup-sources")
@Tag(name = "Backup sources", description = "Resources whose Azure backups the organization follows")
public class BackupSourceController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceController.class);

    private final BackupSourceService sourceService;
    private final BackupSourceSyncService sourceSyncService;
    private final BackupSourceQueryService sourceQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the sources by name, optionally narrowed by search, status, connection and system.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List backup sources", description = "Every backup source of the organization, by name, "
            + "with its status, the reason for it and the compliance asset it follows. Optional filters, combined: "
            + "search matches the name or the resource name, partial and case ignored; status; connectionId, exact; "
            + "system; assetId, exact; assetMissing, true for the sources not linked to an asset yet. sortBy takes "
            + "name, "
            + "status, lastBackupAt, lastSyncedAt, retentionDays or createdAt")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "GUEST role (ORG_SEC_003), no access to Kazan "
                    + "(APP_SEC_001), not a member, or membership or organization disabled (ORG_SEC_001, "
                    + "ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Unknown status or system, malformed connection or "
                    + "asset id, or search too long (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<BackupSourceListResponse>>> listSources(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject BackupSourceQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, BackupSourceControllerLogConstant.SOURCE_LIST_REQUEST);

        List<BackupSourceListResponse> response = sourceQueryService.listSources(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                BackupSourceControllerLogConstant.SOURCE_LIST_COMPLETED);

        return ResponseUtil.ok(BackupSourceControllerResponseConstant.RESPONSE_SOURCE_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Reads one source with its protection settings, its containers and the names of its connection and
     * subscription.
     *
     * Bigger picture:
     * The detail page of a source loads this; its runs come from the run list filtered by the source. Members and
     * above may read it, like the list. The work is done by {@link BackupSourceQueryService#getSourceDetail}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param sourceId       the source to read
     * @return the source as a {@link BackupSourceDetailResponse}, wrapped in the standard response
     */
    @GetMapping("/{sourceId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get backup source", description = "One backup source with its status and reason, its "
            + "protection settings, the containers of a storage account with whether the vault copies each, and the "
            + "names of its connection and subscription")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, "
                    + "or malformed source id (GEN_API_001)"),
            @ApiResponse(responseCode = "403", description = "GUEST role (ORG_SEC_003), no access to Kazan "
                    + "(APP_SEC_001), not a member, or membership or organization disabled (ORG_SEC_001, "
                    + "ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Backup source not found or of another organization "
                    + "(KAZ_NOT_023)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<BackupSourceDetailResponse>> getSource(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID sourceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, BackupSourceControllerLogConstant.SOURCE_GET_REQUEST);

        BackupSourceDetailResponse response = sourceQueryService.getSourceDetail(organizationId, sourceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, BackupSourceControllerLogConstant.SOURCE_GET_COMPLETED);

        return ResponseUtil.ok(BackupSourceControllerResponseConstant.RESPONSE_SOURCE_RETRIEVED, response);
    }

    /**
     * Adds a source and runs its first sync.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create backup source", description = "Follows the backups of an Azure PostgreSQL "
            + "flexible server, named by its ACTIVE compliance asset (assetId; resourceId is a deprecated alias "
            + "resolved to the asset with that resource id), through a CONNECTED Azure connection of the "
            + "organization, then syncs it once; the "
            + "answer carries the result of that sync, FAILING with the error code when Azure refused. "
            + "Organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), no "
                    + "access to Kazan (APP_SEC_001), not a member, or membership or organization disabled "
                    + "(ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Azure connection not found or of another "
                    + "organization (AZR_NOT_001)"),
            @ApiResponse(responseCode = "409", description = "The connection is not CONNECTED (AZR_STA_001), did "
                    + "not list the resource's subscription at its last check (AZR_STA_006), or the organization "
                    + "already follows the asset (KAZ_STA_024) or has a source with this name (KAZ_STA_025)"),
            @ApiResponse(responseCode = "422", description = "The asset is unknown, of another organization, not "
                    + "ACTIVE or not a PostgreSQL server (KAZ_VAL_089), its resource id is malformed (AZR_VAL_002) "
                    + "or not a PostgreSQL flexible server (AZR_VAL_003), or invalid request, such as both or "
                    + "neither of assetId and resourceId (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<BackupSourceDetailResponse>> createSource(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid BackupSourceRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                BackupSourceControllerLogConstant.SOURCE_CREATE_REQUEST);

        BackupSourceDetailResponse response = sourceSyncService.createAndSyncSource(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                BackupSourceControllerLogConstant.SOURCE_CREATE_COMPLETED);

        return ResponseUtil.created(BackupSourceControllerResponseConstant.RESPONSE_SOURCE_CREATED, response);
    }

    /**
     * Syncs a source with Azure now.
     */
    @PostMapping("/{sourceId}/sync")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Sync backup source", description = "Reads the resource and its backups from Azure now "
            + "and returns the source with the stored result: 200 also when Azure refused, with status FAILING and "
            + "the error code in lastError. Organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Sync ran; see status and lastError"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, "
                    + "or malformed source id (GEN_API_001)"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), no "
                    + "access to Kazan (APP_SEC_001), not a member, or membership or organization disabled "
                    + "(ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Backup source not found or of another organization "
                    + "(KAZ_NOT_023)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<BackupSourceDetailResponse>> syncSource(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID sourceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, BackupSourceControllerLogConstant.SOURCE_SYNC_REQUEST);

        BackupSourceDetailResponse response = sourceSyncService.syncSourceNow(organizationId, sourceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                BackupSourceControllerLogConstant.SOURCE_SYNC_COMPLETED);

        return ResponseUtil.ok(BackupSourceControllerResponseConstant.RESPONSE_SOURCE_SYNCED, response);
    }

    /**
     * Purpose:
     * Stops following a source; the source and its runs are soft deleted.
     *
     * Bigger picture:
     * The rows stay, so deleted evidence that cited a run keeps a valid reference, while
     * every read leaves the source and its runs out and its name and resource are free to
     * follow again. Refused while live evidence uses one of its runs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param sourceId       the source to delete
     * @return the standard response without data
     */
    @DeleteMapping("/{sourceId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete backup source", description = "Stops following the backups of the resource: the "
            + "source and the runs Oba stored are soft deleted, are no longer returned, and the name and resource "
            + "can be followed again; the hourly vault discovery does not bring it back, and a vault without "
            + "another live source is no longer followed; nothing changes in Azure. Refused while compliance "
            + "evidence that is not deleted refers to one of its runs. Organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, "
                    + "or malformed source id (GEN_API_001)"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), no "
                    + "access to Kazan (APP_SEC_001), not a member, or membership or organization disabled "
                    + "(ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Backup source not found or of another organization "
                    + "(KAZ_NOT_023)"),
            @ApiResponse(responseCode = "409", description = "Compliance evidence that is not deleted refers to a run "
                    + "of the source (KAZ_STA_027)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteSource(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID sourceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                BackupSourceControllerLogConstant.SOURCE_DELETE_REQUEST);

        sourceService.deleteSource(organizationId, sourceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                BackupSourceControllerLogConstant.SOURCE_DELETE_COMPLETED);

        return ResponseUtil.ok(BackupSourceControllerResponseConstant.RESPONSE_SOURCE_DELETED);
    }
}
