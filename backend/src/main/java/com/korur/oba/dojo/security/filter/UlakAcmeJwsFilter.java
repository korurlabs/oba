package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeJwsVerification;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.validator.AppleAcmeJwsValidator;
import com.korur.oba.connect.apple.validator.AppleAcmeRequestValidator;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.exception.internal.infrastructure.ErrorResponse;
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
 * {@link UlakAcmePrincipal} carrying the verified payload; every other request goes on unauthenticated
 * and the chain answers 401, also for an unknown connection, so the paths never reveal which
 * connections exist. Every check reads the decoded path within the application, the one the chain's
 * matchers and the MVC routing take, so a percent-encoded resource such as new%2Dorder is checked as the
 * new-order it is routed to and never skips the enrollment gate. The filter is created by its chain and is no Spring bean, so Spring Boot does not
 * also register it for every request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@RequiredArgsConstructor
public class UlakAcmeJwsFilter extends OncePerRequestFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakAcmeJwsFilter.class);
    private static final String FIELD_LIMIT_BYTES = "limitBytes";

    private final AppleAcmeRequestValidator appleAcmeRequestValidator;
    private final AppleAcmeJwsValidator appleAcmeJwsValidator;
    private final ObjectMapper objectMapper;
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
            refuseTooLarge(request, response);
            return;
        }
        // Verify the JWS against the path connection.
        AppleAcmeJwsVerification verification =
                appleAcmeJwsValidator.authenticate(connection.get(), requestPath, body);
        if (verification.principal() == null) {
            pass(request, response, filterChain, SecurityLogConstant.OUTCOME_JWS_REFUSED);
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

    private void refuseTooLarge(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Name the limit and the declared length only, never a byte of the body.
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.ULAK_ACME_BODY_TOO_LARGE,
                request.getMethod(), request.getRequestURI(), SecurityConstant.ULAK_ACME_MAX_BODY_BYTES,
                request.getContentLengthLong());
        ExceptionDomainAppleError error = ExceptionDomainAppleError.API_APPLE_ACME_BODY_TOO_LARGE;
        CustomResponse<Void> body = new CustomResponse<>(false, error.getMessage(), null, null,
                new ErrorResponse(error.getCode(), error.getMessage(),
                        Map.of(FIELD_LIMIT_BYTES, SecurityConstant.ULAK_ACME_MAX_BODY_BYTES)));
        response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        try {
            objectMapper.writeValue(response.getWriter(), body);
        } catch (IOException | JacksonException e) {
            loggingService.error(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.ULAK_ACME_ERROR_WRITE_FAILED, e,
                    request.getMethod(), request.getRequestURI());
            throw e;
        }
    }
}
