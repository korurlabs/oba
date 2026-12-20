package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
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
import com.korur.oba.shrine.device.dto.request.DeviceOwnerUpdateRequest;
import com.korur.oba.shrine.device.dto.request.DeviceQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.service.DeviceQueryService;
import com.korur.oba.shrine.device.service.DeviceService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller for the Macs an organization manages through Ulak, used by its admins. Every path is
 * scoped by the X-Organization-ID header, and a device of another organization answers like a missing one.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(DeviceConstant.DEVICES_PATH)
@Tag(name = "Ulak | Device Management", description = "The organization's managed Macs and who uses them")
public class DeviceController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceController.class);

    private final DeviceService deviceService;
    private final DeviceQueryService deviceQueryService;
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
