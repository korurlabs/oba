package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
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
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;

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
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceControllerLogConstant;
import com.korur.oba.shrine.device.constant.controller.DeviceControllerResponseConstant;
import com.korur.oba.shrine.device.dto.request.DeviceCommandQueryRequest;
import com.korur.oba.shrine.device.dto.request.DeviceFindingQueryRequest;
import com.korur.oba.shrine.device.dto.request.DeviceInstalledAppQueryRequest;
import com.korur.oba.shrine.device.dto.request.DeviceOwnerUpdateRequest;
import com.korur.oba.shrine.device.dto.request.DeviceQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceCommandResponse;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;
import com.korur.oba.shrine.device.dto.response.DeviceDetailResponse;
import com.korur.oba.shrine.device.dto.response.DeviceInstalledAppResponse;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.dto.response.DeviceProfileStatusResponse;
import com.korur.oba.shrine.device.service.DeviceCommandQueryService;
import com.korur.oba.shrine.device.service.DeviceFindingQueryService;
import com.korur.oba.shrine.device.service.DeviceInstalledAppQueryService;
import com.korur.oba.shrine.device.service.DeviceProfileStatusQueryService;
import com.korur.oba.shrine.device.service.DeviceInventoryService;
import com.korur.oba.shrine.device.service.DeviceQueryService;
import com.korur.oba.shrine.device.service.DeviceService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller for the Macs an organization manages through Ulak, used by its admins. Every path is
 * scoped by the X-Organization-ID header, and a device of another organization answers like a missing one.
 *
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(DeviceConstant.DEVICES_PATH)
@Tag(name = "Ulak | Device Management", description = "The organization's managed Macs and who uses them")
public class DeviceController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceController.class);

    private final DeviceService deviceService;
    private final DeviceQueryService deviceQueryService;
    private final DeviceCommandQueryService deviceCommandQueryService;
    private final DeviceInstalledAppQueryService deviceInstalledAppQueryService;
    private final DeviceProfileStatusQueryService deviceProfileStatusQueryService;
    private final DeviceInventoryService deviceInventoryService;
    private final DeviceFindingQueryService deviceFindingQueryService;
    private final LoggingService loggingService;

    /**
     * Lists one page of the organization's managed Macs.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List devices", description = "One page of the organization's managed Macs with their "
            + "owner, status and last check-in, filtered by search, owner, macOS version, status and last "
            + "check-in; organization admins only, because the list names people")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid paging, filter or sort (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DeviceListResponse>>> listDevices(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject DeviceQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.LIST_REQUEST);

        Page<DeviceListResponse> response = deviceQueryService.listDevices(organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.LIST_COMPLETED,
                response.getNumberOfElements());

        return ResponseUtil.ok(DeviceControllerResponseConstant.RESPONSE_DEVICES_RETRIEVED, response);
    }

    /**
     * Lists the open Kazan findings of a set of the organization's Macs, such as one page of the device list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @GetMapping(DeviceConstant.FINDINGS_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List device findings", description = "For each given Mac of the organization, its open "
            + "Kazan findings (tickets of failed device rules that are not DONE), oldest first, with their count; "
            + "ids of another organization or of deleted Macs are left out; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "No device id, more than 50, or an empty one "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DeviceComplianceResponse>>> listDeviceFindings(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject DeviceFindingQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.FINDINGS_REQUEST,
                request.getDeviceIds().size());

        List<DeviceComplianceResponse> response = deviceFindingQueryService.listDeviceFindings(organizationId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.FINDINGS_COMPLETED,
                response.size());

        return ResponseUtil.ok(DeviceControllerResponseConstant.RESPONSE_FINDINGS_RETRIEVED, response);
    }

    /**
     * Reads the open Kazan findings of one managed Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @GetMapping(DeviceConstant.DEVICE_FINDINGS_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Get device findings", description = "The Mac's open Kazan findings (tickets of failed "
            + "device rules that are not DONE), oldest first, with their count; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceComplianceResponse>> getDeviceFindings(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.DEVICE_FINDINGS_REQUEST,
                deviceId);

        DeviceComplianceResponse response = deviceFindingQueryService.getDeviceFindings(organizationId, deviceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DeviceControllerLogConstant.DEVICE_FINDINGS_COMPLETED, deviceId, response.openFindingCount());

        return ResponseUtil.ok(DeviceControllerResponseConstant.RESPONSE_FINDINGS_RETRIEVED, response);
    }

    /**
     * Reads one managed Mac with its owner and the identity it answers under.
     */
    @GetMapping(DeviceConstant.DEVICE_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Get device", description = "One managed Mac with its inventory, assigned and reported "
            + "owner, and active enrollment with the certificate end; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceDetailResponse>> getDevice(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.DETAIL_REQUEST, deviceId);

        DeviceDetailResponse response = deviceQueryService.getDevice(organizationId, deviceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.DETAIL_COMPLETED,
                deviceId);

        return ResponseUtil.ok(DeviceControllerResponseConstant.RESPONSE_DEVICE_RETRIEVED, response);
    }

    /**
     * Lists one page of the commands queued for a Mac.
     */
    @GetMapping(DeviceConstant.COMMANDS_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List device commands", description = "One page of a Mac's MDM commands, newest first "
            + "by default, without payload, result or ErrorChain; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "Invalid paging or sort (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DeviceCommandResponse>>> listCommands(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId,
            @Valid @ModelAttribute @ParameterObject DeviceCommandQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.COMMANDS_REQUEST,
                deviceId);

        Page<DeviceCommandResponse> response = deviceCommandQueryService.listCommands(organizationId, deviceId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.COMMANDS_COMPLETED,
                deviceId, response.getNumberOfElements());

        return ResponseUtil.ok(DeviceControllerResponseConstant.RESPONSE_COMMANDS_RETRIEVED, response);
    }

    /**
     * Asks a Mac for fresh inventory now.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @PostMapping(DeviceConstant.COMMANDS_REFRESH_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Refresh device inventory", description = "Queues the daily inventory "
            + "commands (device information, security state, installed apps and profiles) for the Mac and wakes "
            + "it, each unless one of its kind is still waiting; answers the commands it queued, empty when all were waiting; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "202", description = "Inventory commands queued"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001)"),
            @ApiResponse(responseCode = "409", description = "The device has no active enrollment (DEV_STA_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DeviceCommandResponse>>> refreshInventory(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.REFRESH_REQUEST,
                deviceId);

        List<DeviceCommandResponse> response = deviceInventoryService.refreshInventory(user, organizationId,
                deviceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.REFRESH_COMPLETED,
                deviceId, response.size());

        return ResponseUtil.accepted(DeviceControllerResponseConstant.RESPONSE_INVENTORY_REFRESH_QUEUED, response);
    }

    /**
     * Lists one page of the apps a Mac listed in its latest app list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     */
    @GetMapping(DeviceConstant.INSTALLED_APPS_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List device installed apps", description = "One page of the apps the Mac listed in "
            + "its latest InstalledApplicationList answer, by name by default; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "Invalid paging or sort (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DeviceInstalledAppResponse>>> listInstalledApps(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId,
            @Valid @ModelAttribute @ParameterObject DeviceInstalledAppQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.INSTALLED_APPS_REQUEST,
                deviceId);

        Page<DeviceInstalledAppResponse> response = deviceInstalledAppQueryService.listInstalledApps(organizationId,
                deviceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.INSTALLED_APPS_COMPLETED,
                deviceId, response.getNumberOfElements());

        return ResponseUtil.ok(DeviceControllerResponseConstant.RESPONSE_INSTALLED_APPS_RETRIEVED, response);
    }

    /**
     * Lists each profile of the organization expected on a Mac, with whether the Mac has its current version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @GetMapping(DeviceConstant.PROFILES_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List device profile statuses", description = "Each device profile of the organization "
            + "expected on the Mac, by name, as CURRENT, OUTDATED, MISSING or NOT_REPORTED against the Mac's latest "
            + "ProfileList answer; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DeviceProfileStatusResponse>>> listProfileStatuses(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.PROFILES_REQUEST,
                deviceId);

        List<DeviceProfileStatusResponse> response = deviceProfileStatusQueryService.listProfileStatuses(
                organizationId, deviceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.PROFILES_COMPLETED,
                deviceId, response.size());

        return ResponseUtil.ok(DeviceControllerResponseConstant.RESPONSE_PROFILES_RETRIEVED, response);
    }

    /**
     * Sets or changes the person who uses a Mac.
     */
    @PutMapping(DeviceConstant.OWNER_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Assign device owner", description = "Sets or changes the owner of a Mac to an active "
            + "person of the organization, for example to confirm the owner the Mac reports; audited; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing owner, or missing or malformed "
                    + "X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Device not found or of another organization "
                    + "(DEV_NOT_001), or the owner is not an active person of the organization (DEV_NOT_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DeviceOwnerResponse>> assignOwner(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID deviceId,
            @Valid @RequestBody DeviceOwnerUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.OWNER_ASSIGN_REQUEST,
                deviceId);

        DeviceOwnerResponse response = deviceService.assignOwner(user, organizationId, deviceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DeviceControllerLogConstant.OWNER_ASSIGN_COMPLETED,
                deviceId);

        return ResponseUtil.ok(DeviceControllerResponseConstant.RESPONSE_OWNER_ASSIGNED, response);
    }
}
