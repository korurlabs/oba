package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
import com.korur.oba.shrine.device.constant.DeviceLoginSettingsConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceLoginSettingsControllerLogConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceLoginSettingsControllerResponseConstant;
import com.korur.oba.shrine.device.dto.request.DeviceLoginSettingsUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.service.DeviceLoginSettingsQueryService;
import com.korur.oba.shrine.device.service.DeviceLoginSettingsService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * REST controller for where the people of the organization sign in on their Macs. Every path is scoped by the
 * X-Organization-ID header.
 *
 * Bigger picture:
 * Administrators read the settings; only an OWNER changes them, because the issuer decides which server signs
 * people in on every Mac. A change is based on the version the OWNER read, so an older copy never overwrites a
 * newer one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(DeviceLoginSettingsConstant.DEVICE_LOGIN_SETTINGS_PATH)
@Tag(name = "Ulak | Device Login Settings Management", description = "Where people sign in on the managed Macs")
public class DeviceLoginSettingsController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginSettingsController.class);

    private final DeviceLoginSettingsService deviceLoginSettingsService;
    private final DeviceLoginSettingsQueryService deviceLoginSettingsQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns where the people of the organization sign in on their Macs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param organizationId the organization, from the X-Organization-ID header
     * @return the settings, with the version a change must send back
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Get device login settings", description = "Returns the login server and Apple team of the "
            + "Macs' login app, with the version a change must send back; organization admins and owners")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an administrator of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "The Macs have no login server yet, so a first save "
                    + "sends version 0 (DEV_NOT_007)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceLoginSettingsResponse>> getSettings(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceLoginSettingsControllerLogConstant.SETTINGS_GET_REQUEST);
        // Read the settings without writing anything.
        DeviceLoginSettingsResponse response = deviceLoginSettingsQueryService.getSettings(organizationId);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceLoginSettingsControllerLogConstant.SETTINGS_GET_COMPLETED, response.issuer());
        return ResponseUtil.ok(DeviceLoginSettingsControllerResponseConstant.RESPONSE_SETTINGS_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Sets where the people of the organization sign in on their Macs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param user           the caller
     * @param organizationId the organization, from the X-Organization-ID header
     * @param request        the issuer and the Apple team, with the version the OWNER read
     * @return the stored settings
     */
    @PutMapping
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Save device login settings", description = "Replaces the login server and the Apple "
            + "team of the login app as a whole, based on the version the client read (0 while there are none); "
            + "audited; organization owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, or a "
                    + "body that is not JSON (GEN_API_001)"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "409", description = "This server is not set up to register the "
                    + "organization's Macs at the issuer (DEV_STA_006), or the settings changed since the client "
                    + "read them (DEV_STA_007)"),
            @ApiResponse(responseCode = "422", description = "Missing or malformed issuer or team ID, or a missing "
                    + "version"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceLoginSettingsResponse>> saveSettings(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody DeviceLoginSettingsUpdateRequest request) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceLoginSettingsControllerLogConstant.SETTINGS_SAVE_REQUEST, request.issuer(), request.teamId());
        // Check the issuer and the version, store the settings and audit the change.
        DeviceLoginSettingsResponse response = deviceLoginSettingsService.saveSettings(user, organizationId, request);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceLoginSettingsControllerLogConstant.SETTINGS_SAVE_COMPLETED);
        return ResponseUtil.ok(DeviceLoginSettingsControllerResponseConstant.RESPONSE_SETTINGS_SAVED, response);
    }

    /**
     * Purpose:
     * Removes the settings, so no further Mac gets a login profile; a Mac that has one keeps it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param user           the caller
     * @param organizationId the organization, from the X-Organization-ID header
     * @return an empty response
     */
    @DeleteMapping
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Remove device login settings", description = "Removes the login server and the Apple "
            + "team, so no further Mac gets a login profile; a Mac that has one keeps it; audited; organization "
            + "owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "The Macs have no login server yet (DEV_NOT_007)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> removeSettings(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceLoginSettingsControllerLogConstant.SETTINGS_REMOVE_REQUEST);
        // Delete the settings and audit the change.
        deviceLoginSettingsService.removeSettings(user, organizationId);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceLoginSettingsControllerLogConstant.SETTINGS_REMOVE_COMPLETED);
        return ResponseUtil.ok(DeviceLoginSettingsControllerResponseConstant.RESPONSE_SETTINGS_REMOVED);
    }
}
