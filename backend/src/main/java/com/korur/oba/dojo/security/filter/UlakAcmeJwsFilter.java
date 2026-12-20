package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

// 2. Third-party
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeJwsVerification;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.enums.AppleAcmeProblemType;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleAcmeProblemHelper;
import com.korur.oba.connect.apple.validator.AppleAcmeJwsValidator;
import com.korur.oba.connect.apple.validator.AppleAcmeRequestValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;
import com.korur.oba.dojo.security.helper.RequestPathHelper;

/**
 * Purpose:
 * Authenticates a signed ACME request on its JWS.
 *
 * Bigger picture:
 * The connection in the path fixes the organization, and the JWS proves the account key. The body is
 * read here, within {@link SecurityConstant#ULAK_ACME_MAX_BODY_BYTES}, because the signature covers it;
 * a larger body answers 413 before any key is looked up. Only a verified request becomes a
 * {@link UlakAcmePrincipal} carrying the verified payload. A refused JWS is answered here with its
 * RFC 8555 problem document and a fresh nonce, because Apple's ACME client retries on badNonce and
 * stops on the other types. An unknown connection goes on unauthenticated and the chain answers 401
 * before any ACME semantics, so the paths never reveal which connections exist. Every check reads the
 * decoded path within the application, the one the chain's matchers and the MVC routing take, so a
 * percent-encoded resource such as new%2Dorder is checked as the new-order it is routed to and never
 * skips the enrollment gate. The filter is created by its chain and is no Spring bean, so Spring Boot
 * does not also register it for every request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@RequiredArgsConstructor
public class UlakAcmeJwsFilter extends OncePerRequestFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakAcmeJwsFilter.class);

    private final AppleAcmeRequestValidator appleAcmeRequestValidator;
    private final AppleAcmeJwsValidator appleAcmeJwsValidator;
    private final AppleAcmeProblemHelper appleAcmeProblemHelper;
    private final LoggingService loggingService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        // Read the path as the routing sees it, decoded, so no encoded resource escapes a check.
        String requestPath = RequestPathHelper.pathWithinApplication(request);
        // The connection in the path decides the organization; an unknown one reads no body.
        Optional<AppleDeviceConnection> connection = appleAcmeRequestValidator.resolveConnection(requestPath);
        if (connection.isEmpty()) {
            pass(request, response, filterChain, SecurityLogConstant.OUTCOME_CONNECTION_UNKNOWN);
            return;
        }
        // Read the signed body within the limit, before anything parses it.
        byte[] body = readBodyWithinLimit(request);
        if (body == null) {
            refuseTooLarge(request, response, connection.get());
            return;
        }
        // Verify the JWS against the path connection.
        AppleAcmeJwsVerification verification =
                appleAcmeJwsValidator.authenticate(connection.get(), requestPath, body);
        if (verification.principal() == null) {
            refuse(request, response, connection.get(), verification.refusal());
            return;
        }
        // Authenticate for this chain only and hand the same bytes on.
        authenticate(verification.principal());
        pass(new CachedBodyRequest(request, body), response, filterChain, SecurityLogConstant.OUTCOME_AUTHENTICATED);
    }

    private void pass(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain,
                      String outcome) throws ServletException, IOException {
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.ULAK_ACME_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), outcome);
        filterChain.doFilter(request, response);
    }

    private static void authenticate(UlakAcmePrincipal principal) {
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.of(new SimpleGrantedAuthority(SecurityConstant.AUTHORITY_INTEGRATION_ULAK_ACME)));
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
    }

    /**
     * Reads the body when it fits the limit, refusing a declared length above it before reading.
     *
     * @return the body, or null when it is larger than the limit
     */
    private static byte[] readBodyWithinLimit(HttpServletRequest request) throws IOException {
        int maxBytes = SecurityConstant.ULAK_ACME_MAX_BODY_BYTES;
        if (request.getContentLengthLong() > maxBytes) {
            return null;
        }
        try (InputStream input = request.getInputStream()) {
            byte[] body = input.readNBytes(maxBytes + 1);
            if (body.length > maxBytes) {
                return null;
            }
            return body;
        }
    }

    private void refuse(HttpServletRequest request, HttpServletResponse response, AppleDeviceConnection connection,
                        AppleAcmeProblemType refusal) throws IOException {
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.ULAK_ACME_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), SecurityLogConstant.OUTCOME_JWS_REFUSED);
        appleAcmeProblemHelper.writeAnswer(response, connection.organizationId(), connection.id(), refusal,
                refusal.getDetail());
    }

    private void refuseTooLarge(HttpServletRequest request, HttpServletResponse response,
                                AppleDeviceConnection connection) throws IOException {
        // Name the limit and the declared length only, never a byte of the body.
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.ULAK_ACME_BODY_TOO_LARGE,
                request.getMethod(), request.getRequestURI(), SecurityConstant.ULAK_ACME_MAX_BODY_BYTES,
                request.getContentLengthLong());
        appleAcmeProblemHelper.writeAnswer(response, connection.organizationId(), connection.id(),
                AppleAcmeProblemType.BODY_TOO_LARGE,
                ExceptionDomainAppleError.API_APPLE_ACME_BODY_TOO_LARGE.getMessage());
    }
}
