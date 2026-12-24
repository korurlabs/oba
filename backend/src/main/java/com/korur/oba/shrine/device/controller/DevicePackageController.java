package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.device.constant.DevicePackageConstant;
import com.korur.oba.shrine.device.constant.controller.DevicePackageControllerLogConstant;
import com.korur.oba.shrine.device.constant.controller.DevicePackageControllerResponseConstant;
import com.korur.oba.shrine.device.dto.request.DevicePackageUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.service.DevicePackageQueryService;
import com.korur.oba.shrine.device.service.DevicePackageService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * REST controller for the apps every managed Mac of the organization must have. Every path is scoped by the
 * X-Organization-ID header.
 *
 * Bigger picture:
 * A registered app reaches every Mac of the organization, like the device baseline, so only an OWNER
 * registers one or stops requiring it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(DevicePackageConstant.DEVICE_PACKAGES_PATH)
@Tag(name = "Ulak | Device Package Management", description = "The apps every managed Mac must have")
public class DevicePackageController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DevicePackageController.class);

    private final DevicePackageService devicePackageService;
    private final DevicePackageQueryService devicePackageQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the apps every managed Mac of the organization must have.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @return the required apps, by name
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List required apps", description = "Lists the apps every managed Mac must have, by "
            + "name, with the package each is installed from; administrators and owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an administrator of the organization "
                    + "(ORG_SEC_003), not a member of it, or membership or organization disabled (ORG_SEC_001, "
                    + "ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DevicePackageResponse>>> listRequiredApps(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        // Record the request; the organization is on every line of it already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DevicePackageControllerLogConstant.REQUIRED_APPS_LIST_REQUEST);
        // Read the required apps.
        List<DevicePackageResponse> response = devicePackageQueryService.listRequiredApps(organizationId);
        // Record how many were returned.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DevicePackageControllerLogConstant.REQUIRED_APPS_LIST_COMPLETED, response.size());
        return ResponseUtil.ok(DevicePackageControllerResponseConstant.RESPONSE_REQUIRED_APPS_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Registers an app every managed Mac of the organization must have, or replaces its package.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the OWNER who registers the app
     * @param organizationId the organization whose Macs install it
     * @param request        the app and the HTTPS address, SHA-256 and size of its package
     * @return the stored package
     */
    @PutMapping
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Register required app", description = "Registers an app every managed Mac must have, by "
            + "its bundle identifier, or replaces its package; every enrolled Mac that misses it installs it within "
            + "minutes, and refuses a downloaded file with another SHA-256; audited; organization owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, or "
                    + "a body that is not JSON"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Missing or malformed bundle identifier, name, "
                    + "version, HTTPS address, SHA-256 or size"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DevicePackageResponse>> registerRequiredApp(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody DevicePackageUpdateRequest request) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DevicePackageControllerLogConstant.REQUIRED_APP_SAVE_REQUEST, request.identifier(),
                request.bundleVersion());
        // Store the package and audit the change.
        DevicePackageResponse response = devicePackageService.registerRequiredApp(user, organizationId, request);
        // Record the stored package.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DevicePackageControllerLogConstant.REQUIRED_APP_SAVE_COMPLETED, response.id());
        return ResponseUtil.ok(DevicePackageControllerResponseConstant.RESPONSE_REQUIRED_APP_SAVED, response);
    }

    /**
     * Purpose:
     * Stops requiring an app on the organization's Macs; the app stays on the Macs that have it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param user           the OWNER who stops requiring the app
     * @param organizationId the organization of the request
     * @param packageId      the device package ID
     * @return an empty answer
     */
    @DeleteMapping(DevicePackageConstant.PACKAGE_PATH)
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Stop requiring app", description = "Stops installing the app on further Macs; it stays on "
            + "the Macs that have it, and an install already queued still runs; audited; organization owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header or "
                    + "package ID"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "The organization requires no app with the ID "
                    + "(DEV_NOT_006)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> stopRequiringApp(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID packageId) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DevicePackageControllerLogConstant.REQUIRED_APP_STOP_REQUEST, packageId);
        // Clear the requirement and audit the change.
        devicePackageService.stopRequiringApp(user, organizationId, packageId);
        // Record that no further Mac is sent the package.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DevicePackageControllerLogConstant.REQUIRED_APP_STOP_COMPLETED, packageId);
        return ResponseUtil.ok(DevicePackageControllerResponseConstant.RESPONSE_REQUIRED_APP_STOPPED);
    }
}
