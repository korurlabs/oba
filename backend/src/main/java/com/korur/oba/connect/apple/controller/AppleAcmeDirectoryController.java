package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.controller.AppleAcmeDirectoryControllerLogConstant;
import com.korur.oba.connect.apple.dto.UlakAcmeDirectoryPrincipal;
import com.korur.oba.connect.apple.dto.response.AppleAcmeDirectoryResponse;
import com.korur.oba.connect.apple.helper.AppleAcmeUrlHelper;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Serves the unsigned ACME reads of an Apple connection: the directory and a new nonce.
 *
 * Bigger picture:
 * A Mac reads these before it has an account key. The ACME protocol fixes the response shapes, so they
 * answer plain RFC 8555 JSON and headers, not the api's response envelope. The connection and its
 * organization come from the directory chain's principal, never from the request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/ulak/acme/{connectionId}")
@Tag(name = "Ulak ACME", description = "ACME server (RFC 8555, device-attest-01) that issues Mac identity certificates")
public class AppleAcmeDirectoryController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeDirectoryController.class);

    private final AppleAcmeNonceService appleAcmeNonceService;
    private final AppleAcmeUrlHelper appleAcmeUrlHelper;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Answers the directory of the connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the connection named by the path
     * @return the directory
     */
    @GetMapping("/directory")
    @Operation(summary = "Read the ACME directory", description = "The URLs a Mac starts ACME from")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Unknown or malformed connection, or device paths off")
    })
    public ResponseEntity<AppleAcmeDirectoryResponse> getDirectory(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmeDirectoryPrincipal principal) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AppleAcmeDirectoryControllerLogConstant.DIRECTORY_REQUEST, principal.connectionId());
        return ResponseEntity.ok(appleAcmeUrlHelper.buildDirectory(principal.connectionId()));
    }

    /**
     * Purpose:
     * Answers a fresh nonce to a HEAD request, with 200 as RFC 8555 section 7.2 asks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the connection named by the path
     * @return an empty answer carrying the Replay-Nonce header
     */
    @RequestMapping(value = "/new-nonce", method = RequestMethod.HEAD)
    @Operation(summary = "Get a new nonce (HEAD)", description = "Answers a Replay-Nonce header for the next request")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Unknown or malformed connection, or device paths off")
    })
    public ResponseEntity<Void> headNonce(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmeDirectoryPrincipal principal) {
        return answerNonce(principal, HttpStatus.OK);
    }

    /**
     * Purpose:
     * Answers a fresh nonce to a GET request, with 204 as RFC 8555 section 7.2 asks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the connection named by the path
     * @return an empty answer carrying the Replay-Nonce header
     */
    @GetMapping("/new-nonce")
    @Operation(summary = "Get a new nonce (GET)", description = "Answers a Replay-Nonce header for the next request")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Unknown or malformed connection, or device paths off")
    })
    public ResponseEntity<Void> getNonce(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmeDirectoryPrincipal principal) {
        return answerNonce(principal, HttpStatus.NO_CONTENT);
    }

    private ResponseEntity<Void> answerNonce(UlakAcmeDirectoryPrincipal principal, HttpStatus status) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AppleAcmeDirectoryControllerLogConstant.NONCE_REQUEST,
                principal.connectionId());
        String nonce = appleAcmeNonceService.issueNonce(principal.organizationId(), principal.connectionId());
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .header(AppleAcmeConstant.HEADER_REPLAY_NONCE, nonce)
                .header(AppleAcmeConstant.HEADER_LINK, appleAcmeUrlHelper.buildIndexLink(principal.connectionId()))
                .build();
    }
}
