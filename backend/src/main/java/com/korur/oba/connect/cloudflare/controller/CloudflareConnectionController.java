package com.korur.oba.connect.cloudflare.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.constant.CloudflareConnectionConstant;
import com.korur.oba.connect.cloudflare.constant.controller.CloudflareConnectionControllerLogConstant;
import com.korur.oba.connect.cloudflare.constant.controller.CloudflareConnectionControllerResponseConstant;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionCreateRequest;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionUpdateRequest;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionService;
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
 * REST controller for an organization's Cloudflare connection, which decides the organization of Ulak's
 * posture requests.
 *
 * Bigger picture:
 * The connection belongs to the organization and not to one app, so its paths sit under no app, and only
 * the organization's owners and admins may read or change it: it decides which Cloudflare account may read
 * the posture of the organization's Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(CloudflareConnectionConstant.CONNECTIONS_PATH)
@Tag(name = "Connect | Cloudflare Connection Management", description = "The organization's link to its "
        + "Cloudflare Zero Trust account, set up by its admins")
public class CloudflareConnectionController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CloudflareConnectionController.class);

    private final CloudflareConnectionService cloudflareConnectionService;
    private final CloudflareConnectionQueryService cloudflareConnectionQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the organization's connection, at most one.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List Cloudflare connections", description = "The organization's connection, or an "
            + "empty list when it has none; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<CloudflareConnectionResponse>>> listConnections(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CloudflareConnectionControllerLogConstant.CONNECTION_LIST_REQUEST);

        List<CloudflareConnectionResponse> response = cloudflareConnectionQueryService.listConnections(organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CloudflareConnectionControllerLogConstant.CONNECTION_LIST_COMPLETED);

        return ResponseUtil.ok(CloudflareConnectionControllerResponseConstant.RESPONSE_CONNECTION_LIST_RETRIEVED,
                response);
    }

    /**
     * Creates the organization's connection.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create Cloudflare connection", description = "Adds the organization's one connection "
            + "with the team domain and AUD tag of its Access application; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "409", description = "The organization already has a connection "
                    + "(CFL_STA_001) or the Access application is connected already (CFL_STA_002)"),
            @ApiResponse(responseCode = "422", description = "Team domain or AUD tag missing or malformed"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<CloudflareConnectionResponse>> createConnection(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody CloudflareConnectionCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CloudflareConnectionControllerLogConstant.CONNECTION_CREATE_REQUEST);

        CloudflareConnectionResponse response = cloudflareConnectionService.createConnection(user, organizationId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CloudflareConnectionControllerLogConstant.CONNECTION_CREATE_COMPLETED, response.id());

        return ResponseUtil.created(CloudflareConnectionControllerResponseConstant.RESPONSE_CONNECTION_CREATED,
                response);
    }

    /**
     * Replaces the team domain and the AUD tag of the organization's connection.
     */
    @PutMapping(CloudflareConnectionConstant.CONNECTION_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update Cloudflare connection", description = "Replaces both values, checked against "
            + "the version the admin read; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Connection not found or of another organization "
                    + "(CFL_NOT_001)"),
            @ApiResponse(responseCode = "409", description = "The Access application is connected already "
                    + "(CFL_STA_002) or the version is outdated (CFL_STA_003)"),
            @ApiResponse(responseCode = "422", description = "Team domain or AUD tag missing or malformed, "
                    + "or no version"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<CloudflareConnectionResponse>> updateConnection(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID connectionId,
            @Valid @RequestBody CloudflareConnectionUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CloudflareConnectionControllerLogConstant.CONNECTION_UPDATE_REQUEST, connectionId);

        CloudflareConnectionResponse response = cloudflareConnectionService.updateConnection(user, organizationId,
                connectionId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CloudflareConnectionControllerLogConstant.CONNECTION_UPDATE_COMPLETED, connectionId);

        return ResponseUtil.ok(CloudflareConnectionControllerResponseConstant.RESPONSE_CONNECTION_UPDATED, response);
    }

    /**
     * Deletes the organization's connection.
     */
    @DeleteMapping(CloudflareConnectionConstant.CONNECTION_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete Cloudflare connection", description = "Removes the connection, after which no "
            + "posture request resolves to the organization; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Connection not found or of another organization "
                    + "(CFL_NOT_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteConnection(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID connectionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CloudflareConnectionControllerLogConstant.CONNECTION_DELETE_REQUEST, connectionId);

        cloudflareConnectionService.deleteConnection(user, organizationId, connectionId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CloudflareConnectionControllerLogConstant.CONNECTION_DELETE_COMPLETED, connectionId);

        return ResponseUtil.ok(CloudflareConnectionControllerResponseConstant.RESPONSE_CONNECTION_DELETED);
    }
}
