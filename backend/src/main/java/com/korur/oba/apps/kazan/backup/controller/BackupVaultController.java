package com.korur.oba.apps.kazan.backup.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.controller.BackupVaultControllerLogConstant;
import com.korur.oba.apps.kazan.backup.constant.controller.BackupVaultControllerResponseConstant;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowResult;
import com.korur.oba.apps.kazan.backup.dto.request.BackupVaultCreateRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupVaultDetailResponse;
import com.korur.oba.apps.kazan.backup.service.BackupVaultDiscoveryService;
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
 * REST controller for the Azure Backup vaults an organization follows. Adding one vault creates one backup source
 * per storage account it protects, and the hourly job adds the accounts it starts protecting later.
 *
 * Bigger picture:
 * The vault is not a source: it is where Kazan reads the backups of the storage accounts it protects; see
 * {@link com.korur.oba.apps.kazan.backup.entity.BackupVault} for why. Only organization admins may follow a
 * vault. Everything is read from Azure; Oba never changes a vault or a backup.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/backup-vaults")
@Tag(name = "Backup vaults", description = "Azure Backup vaults whose storage account backups the organization "
        + "follows")
public class BackupVaultController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupVaultController.class);

    private final BackupVaultDiscoveryService vaultDiscoveryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Follows a backup vault and adds a source for every storage account it backs up.
     *
     * Bigger picture:
     * An admin enters the vault once instead of each storage account. A vault already followed is checked again,
     * which brings back storage accounts whose source was removed, so the answer is 200 with the sources added
     * now; a vault followed for the first time answers 201. The work is done by
     * {@link BackupVaultDiscoveryService#followVault}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param request        the connection and the vault's resource id
     * @return the vault with the sources this request added, as a {@link BackupVaultDetailResponse}
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Follow backup vault", description = "Follows an Azure Backup vault through a CONNECTED "
            + "Azure connection of the organization and adds a backup source for every storage account whose blobs "
            + "it backs up, checking each with Azure at once. The answer names the sources this request added; a "
            + "vault already followed is checked again and answers 200 with the sources added now, possibly none. "
            + "Storage accounts the vault backs up later are added by the hourly check. A storage account the "
            + "organization's asset inventory does not hold as an ACTIVE asset gets no source; "
            + "resourcesNotInInventory lists those resource ids, so the admin runs asset discovery and adds the "
            + "vault again. Organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The vault was already followed and was checked again"),
            @ApiResponse(responseCode = "201", description = "The vault is followed now"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), no "
                    + "access to Kazan (APP_SEC_001), not a member, or membership or organization disabled "
                    + "(ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Azure connection not found or of another "
                    + "organization (AZR_NOT_001), or the vault does not exist or the connection cannot see it "
                    + "(AZR_NOT_004)"),
            @ApiResponse(responseCode = "409", description = "The connection is not CONNECTED (AZR_STA_001) or did "
                    + "not list the vault's subscription at its last check (AZR_STA_006)"),
            @ApiResponse(responseCode = "422", description = "Malformed resource id (AZR_VAL_002), not a "
                    + "Microsoft.DataProtection/backupVaults resource (AZR_VAL_004), or invalid request "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error"),
            @ApiResponse(responseCode = "502", description = "Azure unreachable (AZR_UPS_005), refused the "
                    + "connection's credentials (AZR_UPS_006) or token exchange (AZR_UPS_009), or answered "
                    + "unexpectedly (AZR_UPS_008)"),
            @ApiResponse(responseCode = "503", description = "Azure rate limited the reads (AZR_UPS_007)")
    })
    public ResponseEntity<CustomResponse<BackupVaultDetailResponse>> followVault(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid BackupVaultCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, BackupVaultControllerLogConstant.VAULT_FOLLOW_REQUEST);

        BackupVaultFollowResult result = vaultDiscoveryService.followVault(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                BackupVaultControllerLogConstant.VAULT_FOLLOW_COMPLETED);

        return buildFollowAnswer(result);
    }

    /**
     * Purpose:
     * The answer of a follow request: 201 when this request started following the vault, else 200.
     *
     * Bigger picture:
     * The client tells a newly followed vault from one checked again by the status, while the body is the same.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param result the vault with the sources added, and whether this request started following it
     * @return the standard response with the vault
     */
    private static ResponseEntity<CustomResponse<BackupVaultDetailResponse>> buildFollowAnswer(
            BackupVaultFollowResult result) {
        // A vault followed for the first time is a created resource.
        if (result.followedNow()) {
            return ResponseUtil.created(BackupVaultControllerResponseConstant.RESPONSE_VAULT_FOLLOWED, result.vault());
        }
        return ResponseUtil.ok(BackupVaultControllerResponseConstant.RESPONSE_VAULT_ALREADY_FOLLOWED, result.vault());
    }
}
