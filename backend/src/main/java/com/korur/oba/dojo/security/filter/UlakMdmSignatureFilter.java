package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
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
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.validator.AppleMdmRequestValidator;
import com.korur.oba.connect.apple.validator.AppleMdmSignatureValidator;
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
 * Authenticates a managed Mac's check-in and connect on the CMS signature of its body.
 *
 * Bigger picture:
 * The connection in the path fixes the organization; an unknown one reads no body. The body is read here,
 * within {@link SecurityConstant#ULAK_MDM_CHECKIN_MAX_BODY_BYTES}, or
 * {@link SecurityConstant#ULAK_MDM_CONNECT_MAX_BODY_BYTES} on the connect path whose bodies carry command
 * results, because the signature covers it, and a larger body answers 413 before any certificate is parsed. Only a verified request becomes a
 * {@link UlakDevicePrincipal}; every other request goes on unauthenticated and the chain answers 401, also
 * for an unknown connection, so the paths never reveal which connections exist. The log line names the
 * method, the path and the outcome, never the body or the signature. The filter is created by its chain
 * and is no Spring bean, so Spring Boot does not also register it for every request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@RequiredArgsConstructor
public class UlakMdmSignatureFilter extends OncePerRequestFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakMdmSignatureFilter.class);
    private static final String FIELD_LIMIT_BYTES = "limitBytes";
    private static final RequestMatcher CONNECT_MATCHER = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.PUT, SecurityConstant.ULAK_MDM_CONNECT_PATH);

    private final AppleMdmRequestValidator appleMdmRequestValidator;
    private final AppleMdmSignatureValidator appleMdmSignatureValidator;
    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        // The connection in the path decides the organization; an unknown one reads no body. The decoded path
        // within the application is the one the routing matched, so an encoded or prefixed URI names no other id.
        Optional<AppleDeviceConnection> connection =
                appleMdmRequestValidator.resolveConnection(RequestPathHelper.pathWithinApplication(request));
        if (connection.isEmpty()) {
            pass(request, response, filterChain, SecurityLogConstant.OUTCOME_CONNECTION_UNKNOWN);
            return;
        }
        // An unsigned request, or one whose signature is longer than any real one, reads no body either.
        String signature = request.getHeader(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER);
        if (signature == null || signature.isBlank()
                || signature.length() > SecurityConstant.ULAK_MDM_SIGNATURE_MAX_CHARS) {
            pass(request, response, filterChain, SecurityLogConstant.OUTCOME_SIGNATURE_MISSING);
            return;
        }
        // Read the signed body within the limit of its path, before anything parses it.
        int maxBytes = selectBodyLimit(request);
        byte[] body = readBodyWithinLimit(request, maxBytes);
        if (body == null) {
            refuseTooLarge(request, response, maxBytes);
            return;
        }
        // Verify the signature against the path connection.
        Optional<UlakDevicePrincipal> principal = appleMdmSignatureValidator.authenticate(connection.get(), signature,
                body);
        if (principal.isEmpty()) {
            pass(request, response, filterChain, SecurityLogConstant.OUTCOME_SIGNATURE_REFUSED);
            return;
        }
        // Authenticate for this chain only and hand the same bytes on.
        authenticate(principal.get());
        pass(new CachedBodyRequest(request, body), response, filterChain, SecurityLogConstant.OUTCOME_AUTHENTICATED);
    }

    private void pass(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain,
                      String outcome) throws ServletException, IOException {
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.ULAK_MDM_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), outcome);
        filterChain.doFilter(request, response);
    }

    private static void authenticate(UlakDevicePrincipal principal) {
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.of(new SimpleGrantedAuthority(SecurityConstant.AUTHORITY_INTEGRATION_ULAK_DEVICE)));
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
    }

    /** The body limit of the request's path: connect carries command results, check-in only small messages. */
    private static int selectBodyLimit(HttpServletRequest request) {
        if (CONNECT_MATCHER.matches(request)) {
            return SecurityConstant.ULAK_MDM_CONNECT_MAX_BODY_BYTES;
        }
        return SecurityConstant.ULAK_MDM_CHECKIN_MAX_BODY_BYTES;
    }

    /**
     * Reads the body when it fits the limit, refusing a declared length above it before reading.
     *
     * @return the body, or null when it is larger than the limit
     */
    private static byte[] readBodyWithinLimit(HttpServletRequest request, int maxBytes) throws IOException {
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

    private void refuseTooLarge(HttpServletRequest request, HttpServletResponse response, int maxBytes)
            throws IOException {
        // Name the limit and the declared length only, never a byte of the body.
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.ULAK_MDM_BODY_TOO_LARGE,
                request.getMethod(), request.getRequestURI(), request.getContentLengthLong(),
                maxBytes);
        ExceptionDomainAppleError error = ExceptionDomainAppleError.API_APPLE_MDM_BODY_TOO_LARGE;
        CustomResponse<Void> body = new CustomResponse<>(false, error.getMessage(), null, null,
                new ErrorResponse(error.getCode(), error.getMessage(),
                        Map.of(FIELD_LIMIT_BYTES, maxBytes)));
        response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        try {
            objectMapper.writeValue(response.getWriter(), body);
        } catch (IOException | JacksonException e) {
            loggingService.error(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.ULAK_MDM_ERROR_WRITE_FAILED, e,
                    request.getMethod(), request.getRequestURI());
            throw e;
        }
    }
}
