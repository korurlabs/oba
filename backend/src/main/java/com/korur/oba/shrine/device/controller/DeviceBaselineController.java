package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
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
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceBaselineControllerLogConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceBaselineControllerResponseConstant;
import com.korur.oba.shrine.device.dto.request.DeviceBaselineUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceBaselineService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * REST controller for the device baseline, the security settings every managed Mac of the organization is held
 * to. Every path is scoped by the X-Organization-ID header.
 *
 * Bigger picture:
 * Admins read the baseline; only an OWNER changes it, because a change reaches every Mac at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(DeviceBaselineConstant.DEVICE_BASELINE_PATH)
@Tag(name = "Ulak | Device Baseline Management", description = "The security settings every managed Mac follows")
public class DeviceBaselineController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceBaselineController.class);

    private final DeviceBaselineQueryService deviceBaselineQueryService;
    private final DeviceBaselineService deviceBaselineService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the organization's effective device baseline: its own, or the defaults while it has set none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Macs follow the baseline
     * @return the effective baseline
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Get device baseline", description = "Returns the effective device baseline, the "
            + "defaults while the organization has set none, without storing anything; organization admins and "
            + "owners")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin or owner of the organization "
                    + "(ORG_SEC_003), not a member of it, or membership or organization disabled (ORG_SEC_001, "
                    + "ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceBaselineResponse>> getBaseline(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceBaselineControllerLogConstant.GET_REQUEST);
        // Read the baseline in force without writing a row.
        DeviceBaselineResponse response = deviceBaselineQueryService.getBaseline(organizationId);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceBaselineControllerLogConstant.GET_COMPLETED);
        return ResponseUtil.ok(DeviceBaselineControllerResponseConstant.RESPONSE_BASELINE_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Replaces the organization's device baseline as a whole.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param user           the OWNER who changes the baseline
     * @param organizationId the organization whose Macs follow the baseline
     * @param request        the complete new baseline
     * @return the effective baseline after the change
     */
    @PutMapping
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Update device baseline", description = "Replaces the device baseline as a whole, based "
            + "on the version the client read; a change is audited and emailed to every owner, a request equal to "
            + "the baseline in force stores nothing; organization owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "409", description = "The baseline was changed since the client read it "
                    + "(DEV_STA_005)"),
            @ApiResponse(responseCode = "422", description = "A value missing, out of its bounds or malformed"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceBaselineResponse>> updateBaseline(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody DeviceBaselineUpdateRequest request) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceBaselineControllerLogConstant.UPDATE_REQUEST);
        // Store a change, audit it and email the owners.
        DeviceBaselineResponse response = deviceBaselineService.updateBaseline(user, organizationId, request);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceBaselineControllerLogConstant.UPDATE_COMPLETED);
        return ResponseUtil.ok(DeviceBaselineControllerResponseConstant.RESPONSE_BASELINE_UPDATED, response);
    }
}
