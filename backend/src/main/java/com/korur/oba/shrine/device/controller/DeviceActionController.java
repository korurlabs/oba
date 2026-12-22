package com.korur.oba.shrine.device.controller;

// 1. Framework-level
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
import com.korur.oba.shrine.device.constant.DeviceActionConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceRetireConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceActionControllerLogConstant;
import com.korur.oba.shrine.device.dto.request.DeviceEraseRequest;
import com.korur.oba.shrine.device.dto.request.DeviceLockRequest;
import com.korur.oba.shrine.device.dto.request.DeviceRetireRequest;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.device.service.DeviceActionService;
import com.korur.oba.shrine.device.service.DeviceRetireService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Locks or erases a lost Mac, or retires a Mac that leaves the company, for an organization OWNER.
 *
 * Bigger picture:
 * All three answer 202: the command is queued and the Mac runs it when it next checks in, which for a
 * lost Mac may be days later.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(DeviceConstant.DEVICES_PATH)
@Tag(name = "Ulak | Device Management", description = "The organization's managed Macs and who uses them")
public class DeviceActionController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceActionController.class);

    private final DeviceActionService deviceActionService;
    private final DeviceRetireService deviceRetireService;
    private final LoggingService loggingService;

    /**
     * Locks the Mac behind a server-generated PIN.
     */
    @PostMapping(DeviceActionConstant.LOCK_PATH)
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Lock device", description = "Queues a DeviceLock with a six-digit PIN the server "
            + "generates and never returns, and an optional lock screen message; requires the serial typed "
            + "back and a reason, which is audited; three locks and erases per organization per hour; "
            + "organization owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "202", description = "Lock queued"),
            @ApiResponse(responseCode = "400", description = "Serial number does not match (DEV_API_001), or "
                    + "missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001)"),
            @ApiResponse(responseCode = "409", description = "The device has no active enrollment (DEV_STA_001)"),
            @ApiResponse(responseCode = "422", description = "Serial number or reason missing or too long, or "
                    + "message blank or too long"),
            @ApiResponse(responseCode = "429", description = "The organization's lock and erase budget for the "
                    + "hour is spent (GEN_API_004)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceActionResponse>> lock(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId,
            @Valid @RequestBody DeviceLockRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceActionControllerLogConstant.LOCK_REQUEST,
                deviceId);

        DeviceActionResponse response = deviceActionService.lock(user, organizationId, deviceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceActionControllerLogConstant.LOCK_COMPLETED,
                deviceId);
        return ResponseUtil.accepted(DeviceActionConstant.RESPONSE_LOCK_QUEUED, response);
    }

    /**
     * Erases the Mac.
     */
    @PostMapping(DeviceActionConstant.ERASE_PATH)
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Erase device", description = "Queues an EraseDevice; requires the serial typed back "
            + "and a reason, which is audited; cannot be cancelled; three locks and erases per organization "
            + "per hour; organization owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "202", description = "Erase queued"),
            @ApiResponse(responseCode = "400", description = "Serial number does not match (DEV_API_001), or "
                    + "missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001)"),
            @ApiResponse(responseCode = "409", description = "The device has no active enrollment (DEV_STA_001)"),
            @ApiResponse(responseCode = "422", description = "Serial number or reason missing or too long"),
            @ApiResponse(responseCode = "429", description = "The organization's lock and erase budget for the "
                    + "hour is spent (GEN_API_004)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceActionResponse>> erase(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId,
            @Valid @RequestBody DeviceEraseRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceActionControllerLogConstant.ERASE_REQUEST,
                deviceId);

        DeviceActionResponse response = deviceActionService.erase(user, organizationId, deviceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceActionControllerLogConstant.ERASE_COMPLETED,
                deviceId);
        return ResponseUtil.accepted(DeviceActionConstant.RESPONSE_ERASE_QUEUED, response);
    }

    /**
     * Retires the Mac: removes Ulak's profiles from it and ends its owner link.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @PostMapping(DeviceRetireConstant.RETIRE_PATH)
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Retire device", description = "Queues the removal of the Ulak enrollment profile, "
            + "which removes every profile Ulak installed, and ends the owner link. The Mac stays assigned "
            + "in Apple Business. Requires the serial typed back and a reason, which is audited; cannot be "
            + "cancelled; three retirements per organization per hour; organization owners only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "202", description = "Retirement queued"),
            @ApiResponse(responseCode = "400", description = "Serial number does not match (DEV_API_001), or "
                    + "missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an owner of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001)"),
            @ApiResponse(responseCode = "409", description = "The device has no active enrollment (DEV_STA_001), "
                    + "or is already being retired (DEV_STA_004)"),
            @ApiResponse(responseCode = "422", description = "Serial number or reason missing or too long"),
            @ApiResponse(responseCode = "429", description = "The organization's retirement budget for the hour "
                    + "is spent (GEN_API_004)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceActionResponse>> retire(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId,
            @Valid @RequestBody DeviceRetireRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceActionControllerLogConstant.RETIRE_REQUEST,
                deviceId);

        DeviceActionResponse response = deviceRetireService.retire(user, organizationId, deviceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceActionControllerLogConstant.RETIRE_COMPLETED,
                deviceId);
        return ResponseUtil.accepted(DeviceRetireConstant.RESPONSE_RETIRE_QUEUED, response);
    }
}
