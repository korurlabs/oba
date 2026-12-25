package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
import com.korur.oba.shrine.device.constant.DeviceLoginProfileConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceLoginProfileControllerLogConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceLoginProfileControllerResponseConstant;
import com.korur.oba.shrine.device.service.DeviceLoginProfileService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * REST controller to repair the Korur login of one Mac. Every path is scoped by the X-Organization-ID header.
 *
 * Bigger picture:
 * A registration token works once, so a Mac whose registration broke needs a new profile. The endpoint only
 * makes the Mac due again; the scheduled rollout stays the one place that asks the login server for a token.
 * Administrators may ask, because the Mac and its settings already belong to the organization they manage.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(DeviceConstant.DEVICES_PATH)
@Tag(name = "Ulak | Device Login Profile Management", description = "The Korur login of one managed Mac")
public class DeviceLoginProfileController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginProfileController.class);

    private final DeviceLoginProfileService deviceLoginProfileService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Sends a Mac a new login profile with a new registration token.
     *
     * Bigger picture:
     * A profile that still waits for an offline Mac is canceled when the rollout queues the new one, so the Mac
     * installs only the new profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param user           the caller
     * @param organizationId the organization, from the X-Organization-ID header
     * @param deviceId       the Mac to repair
     * @return an empty response
     */
    @PostMapping(DeviceLoginProfileConstant.LOGIN_PROFILE_RENEW_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Renew login profile", description = "Sends the Mac a new login profile within minutes, "
            + "once it reports the login app; everyone who uses the Mac registers again; audited; administrators "
            + "and owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "202", description = "The Mac is due for a new profile"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header or "
                    + "device ID"),
            @ApiResponse(responseCode = "403", description = "Not an administrator of the organization "
                    + "(ORG_SEC_003), not a member of it, or membership or organization disabled (ORG_SEC_001, "
                    + "ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001), or the organization has no login settings (DEV_NOT_007)"),
            @ApiResponse(responseCode = "409", description = "The device has no active enrollment (DEV_STA_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> renewLoginProfile(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceLoginProfileControllerLogConstant.PROFILE_RENEW_REQUEST, deviceId);
        // Make the Mac due for a new profile and audit who asked.
        deviceLoginProfileService.renewLoginProfile(user, organizationId, deviceId);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceLoginProfileControllerLogConstant.PROFILE_RENEW_COMPLETED, deviceId);
        // Accepted, not done: a later rollout run sends the profile once the Mac reports the login app.
        return ResponseUtil.accepted(DeviceLoginProfileControllerResponseConstant.RESPONSE_PROFILE_RENEWED);
    }
}
