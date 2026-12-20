package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.connect.apple.constant.ApnsConstant;
import com.korur.oba.connect.apple.constant.AppleConnectionConstant;
import com.korur.oba.connect.apple.constant.controller.AppleConnectionControllerLogConstant;
import com.korur.oba.connect.apple.constant.controller.AppleConnectionControllerResponseConstant;
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.connect.apple.service.AppleConnectionService;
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
 * REST controller for an organization's Apple connection, which Ulak's Macs enroll through.
 *
 * Bigger picture:
 * The connection belongs to the organization and not to one app, so its paths sit under no app, and only
 * the organization's owners and admins may read or change it. No answer carries a private key or the
 * server token; the only files it hands out are the public Apple Business certificate and the vendor-signed
 * push certificate request.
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

    private final AppleConnectionService appleConnectionService;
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
     * Creates the organization's connection with its generated key pairs.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create Apple connection", description = "Adds the organization's one connection, "
            + "PENDING, and generates its device CA, profile signing, FileVault escrow and Apple Business key "
            + "pairs; takes no body; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "409", description = "The organization already has a connection "
                    + "(APL_STA_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error, among them key pairs that "
                    + "could not be generated (APL_INT_003)")
    })
    public ResponseEntity<CustomResponse<AppleConnectionResponse>> createConnection(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.CONNECTION_CREATE_REQUEST);

        AppleConnectionResponse response = appleConnectionService.createConnection(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.CONNECTION_CREATE_COMPLETED, response.id());

        return ResponseUtil.created(AppleConnectionControllerResponseConstant.RESPONSE_CONNECTION_CREATED, response);
    }

    /**
     * Deletes the organization's connection with every key it holds.
     */
    @DeleteMapping(AppleConnectionConstant.CONNECTION_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete Apple connection", description = "Removes the connection with its keys, "
            + "refused while a Mac of the organization is enrolled; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Connection not found or of another organization "
                    + "(APL_NOT_001)"),
            @ApiResponse(responseCode = "409", description = "An enrollment of the organization is PENDING, "
                    + "AUTHENTICATED or ACTIVE (APL_STA_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteConnection(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID connectionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.CONNECTION_DELETE_REQUEST, connectionId);

        appleConnectionService.deleteConnection(user, organizationId, connectionId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.CONNECTION_DELETE_COMPLETED, connectionId);

        return ResponseUtil.ok(AppleConnectionControllerResponseConstant.RESPONSE_CONNECTION_DELETED);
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

    /**
     * Answers a new vendor-signed push certificate request as a text file, not the JSON envelope, because the
     * admin uploads the file at identity.apple.com as it is. A POST, because every call makes a new push key.
     */
    @PostMapping(value = AppleConnectionConstant.APNS_REQUEST_PATH,
            produces = AppleConnectionConstant.APNS_REQUEST_MEDIA_TYPE)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create a push certificate request", description = "Generates a new push key, kept "
            + "pending beside the active one, and answers its CSR signed with the MDM vendor key, the base64 "
            + "file to upload at identity.apple.com; takes no body; errors answer the usual JSON envelope; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The request, text/plain base64"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Connection not found or of another organization "
                    + "(APL_NOT_001)"),
            @ApiResponse(responseCode = "409", description = "The MDM vendor certificate is not configured "
                    + "(APL_STA_003)"),
            @ApiResponse(responseCode = "500", description = "Internal server error, among them a request that "
                    + "could not be made (APL_INT_004)")
    })
    public ResponseEntity<byte[]> createApnsRequest(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID connectionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.APNS_REQUEST_REQUEST, connectionId);

        String request = appleConnectionService.createApnsRequest(user, organizationId, connectionId);
        byte[] content = request.getBytes(StandardCharsets.US_ASCII);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(ApnsConstant.REQUEST_FILE_NAME)
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.APNS_REQUEST_COMPLETED, connectionId);

        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_PLAIN)
                .contentLength(content.length)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(content);
    }

    /**
     * Stores the push certificate Apple issued for the pending request.
     */
    @PutMapping(value = AppleConnectionConstant.APNS_CERTIFICATE_PATH, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Upload the push certificate", description = "Takes the PEM downloaded from "
            + "identity.apple.com in the file part (at most 64 KiB), checks it belongs to the pending push key and "
            + "keeps the connection's topic, then makes it the active push certificate; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, "
                    + "missing or empty file part (GEN_VAL_001), unreadable certificate (APL_API_002), "
                    + "certificate of another key (APL_API_004), another topic than the connection's "
                    + "(APL_API_006) or no MDM push topic (APL_API_007)"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Connection not found or of another organization "
                    + "(APL_NOT_001)"),
            @ApiResponse(responseCode = "409", description = "No push certificate request is waiting "
                    + "(APL_STA_004)"),
            @ApiResponse(responseCode = "413", description = "File above 64 KiB (GEN_API_008)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AppleConnectionResponse>> uploadApnsCertificate(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID connectionId,
            @RequestPart(ApnsConstant.PART_FILE) MultipartFile file) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.APNS_CERTIFICATE_REQUEST, connectionId);

        AppleConnectionResponse response = appleConnectionService.uploadApnsCertificate(user, organizationId,
                connectionId, file);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.APNS_CERTIFICATE_COMPLETED, connectionId);

        return ResponseUtil.ok(AppleConnectionControllerResponseConstant.RESPONSE_APNS_CERTIFICATE_UPLOADED, response);
    }

    /**
     * Stores the Apple Business server token of the connection once Apple accepted it.
     */
    @PutMapping(value = AppleConnectionConstant.ABM_TOKEN_PATH, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Upload the Apple Business server token", description = "Takes the .p7m downloaded from "
            + "Apple Business in the file part (at most 64 KiB), decrypts it with the connection's key, proves it "
            + "with one call to Apple and only then replaces the stored token; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, "
                    + "missing or empty file part (GEN_VAL_001), or a file that does not decrypt with this "
                    + "connection's key or lacks a token field (APL_API_005)"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "not a member of it, or membership or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Connection not found or of another organization "
                    + "(APL_NOT_001)"),
            @ApiResponse(responseCode = "413", description = "File above 64 KiB (GEN_API_008)"),
            @ApiResponse(responseCode = "500", description = "Internal server error"),
            @ApiResponse(responseCode = "502", description = "Apple refused the token (APL_UPS_002), could not be "
                    + "reached (APL_UPS_001) or answered unreadably (APL_UPS_003)")
    })
    public ResponseEntity<CustomResponse<AppleConnectionResponse>> uploadAbmToken(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID connectionId,
            @RequestPart(AbmConstant.PART_FILE) MultipartFile file) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AppleConnectionControllerLogConstant.ABM_TOKEN_REQUEST,
                connectionId);

        AppleConnectionResponse response = appleConnectionService.uploadAbmToken(user, organizationId, connectionId,
                file);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleConnectionControllerLogConstant.ABM_TOKEN_COMPLETED, connectionId);

        return ResponseUtil.ok(AppleConnectionControllerResponseConstant.RESPONSE_ABM_TOKEN_UPLOADED, response);
    }
}
