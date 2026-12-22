package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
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
import com.korur.oba.shrine.device.constant.DevicePackageConstant;
import com.korur.oba.shrine.device.constant.controller.DevicePackageControllerLogConstant;
import com.korur.oba.shrine.device.constant.controller.DevicePackageControllerResponseConstant;
import com.korur.oba.shrine.device.dto.request.CompanyPortalPackageUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.service.DevicePackageService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * REST controller for the installer packages every managed Mac of the organization installs. Every path is
 * scoped by the X-Organization-ID header.
 *
 * Bigger picture:
 * A registered package reaches every Mac of the organization, like the device baseline, so only an OWNER
 * registers one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(DevicePackageConstant.DEVICE_PACKAGES_PATH)
@Tag(name = "Ulak | Device Package Management", description = "The installer packages every managed Mac installs")
public class DevicePackageController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DevicePackageController.class);

    private final DevicePackageService devicePackageService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Registers or replaces the Company Portal package every enrolled Mac installs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param user           the OWNER who registers the package
     * @param organizationId the organization whose Macs install it
     * @param request        the version, HTTPS address, SHA-256 and size of the package
     * @return the stored package
     */
    @PutMapping(DevicePackageConstant.COMPANY_PORTAL_PATH)
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Register Company Portal", description = "Registers or replaces the Company Portal "
            + "package by its HTTPS address, SHA-256 and size; every enrolled Mac not yet sent this file installs "
            + "it within minutes, and a Mac refuses a downloaded file with another hash; audited; organization "
            + "owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Missing or malformed version, HTTPS address, "
                    + "SHA-256 or size"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DevicePackageResponse>> saveCompanyPortal(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody CompanyPortalPackageUpdateRequest request) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DevicePackageControllerLogConstant.COMPANY_PORTAL_SAVE_REQUEST, request.bundleVersion());
        // Store the package and audit the change.
        DevicePackageResponse response = devicePackageService.saveCompanyPortal(user, organizationId, request);
        // Record the stored package.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DevicePackageControllerLogConstant.COMPANY_PORTAL_SAVE_COMPLETED, response.id());
        return ResponseUtil.ok(DevicePackageControllerResponseConstant.RESPONSE_COMPANY_PORTAL_SAVED, response);
    }
}
