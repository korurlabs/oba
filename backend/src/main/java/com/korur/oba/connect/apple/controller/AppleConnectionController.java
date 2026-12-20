package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConnectionConstant;
import com.korur.oba.connect.apple.constant.controller.AppleConnectionControllerLogConstant;
import com.korur.oba.connect.apple.constant.controller.AppleConnectionControllerResponseConstant;
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * REST controller for an organization's Apple connection, which Ulak's Macs enroll through.
 *
 * Bigger picture:
 * The connection belongs to the organization and not to one app, so its paths sit under no app, and only
 * the organization's owners and admins may read or change it. No answer carries a private key or the
 * server token; the only file it hands out is the public Apple Business certificate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(AppleConnectionConstant.CONNECTIONS_PATH)
@Tag(name = "Connect | Apple Connection Management", description = "The organization's link to Apple Business "
        + "and the Apple push service, set up by its admins")
public class AppleConnectionController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleConnectionController.class);

    private final AppleConnectionQueryService appleConnectionQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the organization's connection, at most one.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "List Apple connections", description = "The organization's connection, or an empty list "
            + "when it has none; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<AppleConnectionResponse>>> listConnections(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.CONNECTION_LIST_REQUEST);

        List<AppleConnectionResponse> response = appleConnectionQueryService.listConnections(organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.CONNECTION_LIST_COMPLETED);

        return ResponseUtil.ok(AppleConnectionControllerResponseConstant.RESPONSE_CONNECTION_LIST_RETRIEVED, response);
    }

    /**
     * Returns the organization's connection by id.
     */
    @GetMapping(AppleConnectionConstant.CONNECTION_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Get Apple connection", description = "The connection's status and the expiry of every "
            + "credential it holds; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Connection not found or of another organization "
                    + "(APL_NOT_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AppleConnectionResponse>> getConnection(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID connectionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.CONNECTION_GET_REQUEST, connectionId);

        AppleConnectionResponse response = appleConnectionQueryService.getConnection(organizationId, connectionId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.CONNECTION_GET_COMPLETED, connectionId);

        return ResponseUtil.ok(AppleConnectionControllerResponseConstant.RESPONSE_CONNECTION_RETRIEVED, response);
    }

    /**
     * Answers the Apple Business certificate as a PEM file, not the JSON envelope, because the admin uploads
     * the file to Apple Business as it is.
     */
    @GetMapping(value = AppleConnectionConstant.ABM_CERTIFICATE_PATH,
            produces = AppleConnectionConstant.PEM_MEDIA_TYPE)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Download the Apple Business certificate", description = "The public certificate of the "
            + "connection's Apple Business key, to upload in Apple Business for the MDM server; errors answer the "
            + "usual JSON envelope; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The certificate, application/x-pem-file"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Connection not found or of another organization "
                    + "(APL_NOT_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<byte[]> getAbmCertificate(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID connectionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.ABM_CERTIFICATE_REQUEST, connectionId);

        String certificate = appleConnectionQueryService.getAbmCertificate(organizationId, connectionId);
        byte[] content = certificate.getBytes(StandardCharsets.US_ASCII);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(AppleConnectionConstant.ABM_CERTIFICATE_FILE_NAME)
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.ABM_CERTIFICATE_COMPLETED, connectionId);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(AppleConnectionConstant.PEM_MEDIA_TYPE))
                .contentLength(content.length)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(content);
    }
}
