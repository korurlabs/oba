package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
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
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceSecretRevealConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceSecretRevealControllerLogConstant;
import com.korur.oba.shrine.device.dto.request.DeviceSecretRevealRequest;
import com.korur.oba.shrine.device.dto.response.DeviceFileVaultKeyRevealResponse;
import com.korur.oba.shrine.device.service.DeviceSecretRevealService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Reveals a Mac's secrets to an organization OWNER who gives a reason.
 *
 * Bigger picture:
 * The answer carries a secret, so it is marked no-store, with Pragma and Expires for HTTP/1.0 caches,
 * and no browser or proxy keeps a copy.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(DeviceConstant.DEVICES_PATH)
@Tag(name = "Ulak | Device Management", description = "The organization's managed Macs and who uses them")
public class DeviceSecretRevealController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceSecretRevealController.class);

    private final DeviceSecretRevealService deviceSecretRevealService;
    private final LoggingService loggingService;

    /**
     * Reveals the Mac's current FileVault recovery key.
     */
    @PostMapping(DeviceSecretRevealConstant.FILEVAULT_KEY_REVEAL_PATH)
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Reveal FileVault recovery key", description = "Returns the Mac's current recovery key "
            + "once, not cached; a managed Mac is asked to replace the key (rotationRequested); audited with the "
            + "reason and emailed to every owner; five reveals per organization per hour; organization owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001), no recovery key escrowed (DEV_NOT_003), or no Apple connection (APL_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "Reason missing, blank or longer than 500 characters"),
            @ApiResponse(responseCode = "429", description = "The organization's reveal budget for the hour is "
                    + "spent (GEN_API_004)"),
            @ApiResponse(responseCode = "500", description = "Internal server error, among them a stored key "
                    + "that cannot be opened (APL_INT_001)")
    })
    public ResponseEntity<CustomResponse<DeviceFileVaultKeyRevealResponse>> revealFileVaultKey(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId,
            @Valid @RequestBody DeviceSecretRevealRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceSecretRevealControllerLogConstant.FILEVAULT_KEY_REVEAL_REQUEST, deviceId);

        DeviceFileVaultKeyRevealResponse response = deviceSecretRevealService.revealFileVaultKey(user,
                organizationId, deviceId, request.reason());

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceSecretRevealControllerLogConstant.FILEVAULT_KEY_REVEAL_COMPLETED, deviceId);

        // The usual envelope, marked not to be cached because it carries the key.
        ResponseEntity<CustomResponse<DeviceFileVaultKeyRevealResponse>> body =
                ResponseUtil.ok(DeviceSecretRevealConstant.RESPONSE_FILEVAULT_KEY_REVEALED, response);
        return ResponseEntity.status(body.getStatusCode())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, DeviceSecretRevealConstant.PRAGMA_NO_CACHE)
                .header(HttpHeaders.EXPIRES, DeviceSecretRevealConstant.EXPIRES_ALREADY)
                .body(body.getBody());
    }
}
