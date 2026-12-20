package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.net.URI;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.controller.AppleAcmeControllerLogConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeAccountRegistration;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.response.AppleAcmeAccountResponse;
import com.korur.oba.connect.apple.helper.AppleAcmeUrlHelper;
import com.korur.oba.connect.apple.service.AppleAcmeAccountService;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The signed ACME endpoints of an Apple connection.
 *
 * Bigger picture:
 * Every request here passed the JWS chain, so the principal names the path connection and, after
 * new-account, the kid account. The answers are bare ACME JSON objects, not the API envelope, because a
 * Mac's ACME client reads RFC 8555 objects. Each answer carries a fresh Replay-Nonce for the Mac's next
 * request and the Link to the directory.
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
public class AppleAcmeController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeController.class);

    private final AppleAcmeAccountService appleAcmeAccountService;
    private final AppleAcmeNonceService appleAcmeNonceService;
    private final AppleAcmeUrlHelper appleAcmeUrlHelper;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Registers the Mac's account key, or answers the account it already has.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request, carrying the new key
     * @return the account, its URL in Location; 201 when created, 200 when it existed
     */
    @PostMapping("/new-account")
    @Operation(summary = "Register an ACME account", description = "Stores the Mac's account key on the connection")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The key already has an account"),
            @ApiResponse(responseCode = "201", description = "Account created"),
            @ApiResponse(responseCode = "400", description = "Payload unreadable, or no account and onlyReturnExisting"),
            @ApiResponse(responseCode = "401", description = "JWS, nonce or connection refused"),
            @ApiResponse(responseCode = "413", description = "Body larger than 64 KiB")
    })
    public ResponseEntity<AppleAcmeAccountResponse> newAccount(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmePrincipal principal) {
        loggingService.debug(LOG_PREFIX, LogLayer.CONTROLLER, AppleAcmeControllerLogConstant.NEW_ACCOUNT_REQUEST,
                principal.connectionId());
        AppleAcmeAccountRegistration registration = appleAcmeAccountService.registerAccount(principal);
        HttpStatus status = HttpStatus.OK;
        if (registration.created()) {
            status = HttpStatus.CREATED;
        }
        URI location = URI.create(appleAcmeUrlHelper.buildUrl(principal.connectionId(),
                AppleAcmeConstant.RESOURCE_ACCOUNT, registration.accountId()));
        return answer(principal, status, location, new AppleAcmeAccountResponse(AppleAcmeConstant.STATUS_VALID));
    }

    private <T> ResponseEntity<T> answer(UlakAcmePrincipal principal, HttpStatus status, URI location, T body) {
        String nonce = appleAcmeNonceService.issueNonce(principal.organizationId(), principal.connectionId());
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .location(location)
                .header(AppleAcmeConstant.HEADER_REPLAY_NONCE, nonce)
                .header(AppleAcmeConstant.HEADER_LINK, appleAcmeUrlHelper.buildIndexLink(principal.connectionId()))
                .body(body);
    }
}
