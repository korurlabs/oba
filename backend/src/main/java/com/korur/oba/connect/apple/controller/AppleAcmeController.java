package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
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
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.controller.AppleAcmeControllerLogConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeAccountRegistration;
import com.korur.oba.connect.apple.dto.AppleAcmeCreatedOrder;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.response.AppleAcmeAccountResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeAuthorizationResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeChallengeResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;
import com.korur.oba.connect.apple.helper.AppleAcmeUrlHelper;
import com.korur.oba.connect.apple.service.AppleAcmeAccountService;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.connect.apple.service.AppleAcmeOrderQueryService;
import com.korur.oba.connect.apple.service.AppleAcmeOrderService;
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
 * Mac's ACME client reads RFC 8555 objects; a refusal is a problem document written by
 * {@link AppleAcmeExceptionHandler}. Each answer carries a fresh Replay-Nonce for the Mac's next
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
    private final AppleAcmeOrderService appleAcmeOrderService;
    private final AppleAcmeOrderQueryService appleAcmeOrderQueryService;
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
            @ApiResponse(responseCode = "401", description = "Unknown connection, or the connection does not enroll Macs"),
            @ApiResponse(responseCode = "403", description = "Signature does not verify (unauthorized)"),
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

    /**
     * Purpose:
     * Places an order for the ClientIdentifier of the Mac's enrollment profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @return the order, its URL in Location
     */
    @PostMapping("/new-order")
    @Operation(summary = "Place an ACME order", description = "Orders a Mac identity certificate for a ClientIdentifier")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Order placed"),
            @ApiResponse(responseCode = "400", description = "Payload unreadable, or no live ClientIdentifier"),
            @ApiResponse(responseCode = "401", description = "Unknown connection"),
            @ApiResponse(responseCode = "403", description = "Signature does not verify (unauthorized)"),
            @ApiResponse(responseCode = "413", description = "Body larger than 64 KiB")
    })
    public ResponseEntity<AppleAcmeOrderResponse> newOrder(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmePrincipal principal) {
        loggingService.debug(LOG_PREFIX, LogLayer.CONTROLLER, AppleAcmeControllerLogConstant.NEW_ORDER_REQUEST,
                principal.connectionId(), principal.accountId());
        AppleAcmeCreatedOrder created = appleAcmeOrderService.createOrder(principal);
        URI location = URI.create(appleAcmeUrlHelper.buildUrl(principal.connectionId(),
                AppleAcmeConstant.RESOURCE_ORDER, created.orderId()));
        return answer(principal, HttpStatus.CREATED, location, created.order());
    }

    /**
     * Purpose:
     * Answers an order of the kid account (POST-as-GET).
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @param orderId   the order
     * @return the order
     */
    @PostMapping("/order/{orderId}")
    @Operation(summary = "Read an ACME order", description = "POST-as-GET of an order of the kid account")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "The payload is not empty"),
            @ApiResponse(responseCode = "401", description = "Unknown connection"),
            @ApiResponse(responseCode = "403", description = "Signature does not verify (unauthorized)"),
            @ApiResponse(responseCode = "404", description = "No such order of this account")
    })
    public ResponseEntity<AppleAcmeOrderResponse> getOrder(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmePrincipal principal,
            @PathVariable UUID orderId) {
        logResource(AppleAcmeConstant.RESOURCE_ORDER, orderId, principal);
        return answer(principal, HttpStatus.OK, null, appleAcmeOrderQueryService.getOrder(principal, orderId));
    }

    /**
     * Purpose:
     * Answers the authorization of an order of the kid account (POST-as-GET).
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @param orderId   the order, which is also the authorization id
     * @return the authorization
     */
    @PostMapping("/authz/{orderId}")
    @Operation(summary = "Read an ACME authorization", description = "POST-as-GET of the authorization of an order")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "The payload is not empty"),
            @ApiResponse(responseCode = "401", description = "Unknown connection"),
            @ApiResponse(responseCode = "403", description = "Signature does not verify (unauthorized)"),
            @ApiResponse(responseCode = "404", description = "No such order of this account")
    })
    public ResponseEntity<AppleAcmeAuthorizationResponse> getAuthorization(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmePrincipal principal,
            @PathVariable UUID orderId) {
        logResource(AppleAcmeConstant.RESOURCE_AUTHORIZATION, orderId, principal);
        return answer(principal, HttpStatus.OK, null, appleAcmeOrderQueryService.getAuthorization(principal, orderId));
    }

    /**
     * Purpose:
     * Answers the device-attest-01 challenge of an order of the kid account: verifies the attestation in
     * the payload, or reads the challenge on a POST-as-GET.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @param orderId   the order, which is also the challenge id
     * @return the challenge
     */
    @PostMapping("/chall/{orderId}")
    @Operation(summary = "Answer an ACME challenge",
            description = "Verifies the device-attest-01 attestation of an order, or reads the challenge")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Attestation refused, order expired or payload unreadable"),
            @ApiResponse(responseCode = "401", description = "Unknown connection"),
            @ApiResponse(responseCode = "403", description = "Signature does not verify (unauthorized)"),
            @ApiResponse(responseCode = "404", description = "No such order of this account")
    })
    public ResponseEntity<AppleAcmeChallengeResponse> answerChallenge(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmePrincipal principal,
            @PathVariable UUID orderId) {
        logResource(AppleAcmeConstant.RESOURCE_CHALLENGE, orderId, principal);
        return answer(principal, HttpStatus.OK, null, appleAcmeOrderService.answerChallenge(principal, orderId));
    }

    /**
     * Purpose:
     * Finalizes a READY order of the kid account with the Mac's certificate request and issues its identity.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account, its payload {csr}
     * @param orderId   the order
     * @return the VALID order, its URL in Location
     */
    @PostMapping("/finalize/{orderId}")
    @Operation(summary = "Finalize an ACME order",
            description = "Issues the Mac identity certificate for a CSR of the attested key")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Certificate issued, order valid"),
            @ApiResponse(responseCode = "400", description = "CSR refused (badCSR), order expired or payload unreadable"),
            @ApiResponse(responseCode = "401", description = "Unknown connection"),
            @ApiResponse(responseCode = "403", description = "Order not ready (orderNotReady), or bad signature"),
            @ApiResponse(responseCode = "404", description = "No such order of this account")
    })
    public ResponseEntity<AppleAcmeOrderResponse> finalizeOrder(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmePrincipal principal,
            @PathVariable UUID orderId) {
        logResource(AppleAcmeConstant.RESOURCE_FINALIZE, orderId, principal);
        AppleAcmeOrderResponse order = appleAcmeOrderService.finalizeOrder(principal, orderId);
        URI location = URI.create(appleAcmeUrlHelper.buildUrl(principal.connectionId(),
                AppleAcmeConstant.RESOURCE_ORDER, orderId));
        return answer(principal, HttpStatus.OK, location, order);
    }

    /**
     * Purpose:
     * Answers the certificate chain of a VALID order of the kid account (POST-as-GET): the Mac's
     * certificate, then the device CA's.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @param orderId   the order, which is also the certificate id
     * @return the chain as application/pem-certificate-chain
     */
    @PostMapping("/cert/{orderId}")
    @Operation(summary = "Download an ACME certificate", description = "POST-as-GET of an issued certificate chain")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The PEM chain, leaf first"),
            @ApiResponse(responseCode = "400", description = "The payload is not empty"),
            @ApiResponse(responseCode = "401", description = "Unknown connection"),
            @ApiResponse(responseCode = "403", description = "Signature does not verify (unauthorized)"),
            @ApiResponse(responseCode = "404", description = "No such order of this account, or no certificate yet")
    })
    public ResponseEntity<String> getCertificate(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakAcmePrincipal principal,
            @PathVariable UUID orderId) {
        logResource(AppleAcmeConstant.RESOURCE_CERTIFICATE, orderId, principal);
        String chain = appleAcmeOrderQueryService.getCertificateChain(principal, orderId);
        String nonce = appleAcmeNonceService.issueNonce(principal.organizationId(), principal.connectionId());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(AppleAcmeConstant.HEADER_REPLAY_NONCE, nonce)
                .header(AppleAcmeConstant.HEADER_LINK, appleAcmeUrlHelper.buildIndexLink(principal.connectionId()))
                .contentType(MediaType.parseMediaType(AppleAcmeConstant.CONTENT_TYPE_PEM_CHAIN))
                .body(chain);
    }

    private void logResource(String resource, UUID orderId, UlakAcmePrincipal principal) {
        loggingService.debug(LOG_PREFIX, LogLayer.CONTROLLER, AppleAcmeControllerLogConstant.RESOURCE_REQUEST,
                resource, orderId, principal.accountId());
    }

    private <T> ResponseEntity<T> answer(UlakAcmePrincipal principal, HttpStatus status, URI location, T body) {
        String nonce = appleAcmeNonceService.issueNonce(principal.organizationId(), principal.connectionId());
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .header(AppleAcmeConstant.HEADER_REPLAY_NONCE, nonce)
                .header(AppleAcmeConstant.HEADER_LINK, appleAcmeUrlHelper.buildIndexLink(principal.connectionId()));
        // Only a created or registered resource names its URL in Location.
        if (location != null) {
            builder.location(location);
        }
        return builder.body(body);
    }
}
