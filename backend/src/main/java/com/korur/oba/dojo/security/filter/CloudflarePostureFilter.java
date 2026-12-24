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
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.validator.CloudflareAccessTokenValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

/**
 * Purpose:
 * Authenticates a posture request of Cloudflare on the Access token in its Cf-Access-Jwt-Assertion header alone.
 *
 * Bigger picture:
 * Only a token {@link CloudflareAccessTokenValidator#authenticate} trusts gets the
 * {@link SecurityConstant#AUTHORITY_INTEGRATION_CLOUDFLARE_POSTURE} authority, with a
 * {@link CloudflarePosturePrincipal} naming the connection and its organization; every other request goes on
 * unauthenticated and the chain answers it 401 with no detail. The body is not read here: its size is held by
 * {@link MultipartSizeLimitFilter} before any chain runs. Created by
 * {@link com.korur.oba.dojo.security.config.CloudflarePostureSecurityConfig} and deliberately no Spring bean, so
 * Spring Boot does not also register it for every request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RequiredArgsConstructor
public class CloudflarePostureFilter extends OncePerRequestFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CloudflarePostureFilter.class);

    private final CloudflareAccessTokenValidator cloudflareAccessTokenValidator;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Authenticates the request when its Access token is trusted, and passes it on either way.
     *
     * Bigger picture:
     * A missing token, or one longer than {@link SecurityConstant#CLOUDFLARE_ACCESS_TOKEN_MAX_CHARS}, never reaches
     * {@link CloudflareAccessTokenValidator#authenticate}; an untrusted request goes on unauthenticated, and the
     * chain of {@link com.korur.oba.dojo.security.config.CloudflarePostureSecurityConfig} answers it 401.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param request     the posture request
     * @param response    its response
     * @param filterChain the rest of the chain
     * @throws ServletException when the rest of the chain fails
     * @throws IOException      when the rest of the chain fails to read or write
     */
    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        // Record that a posture request arrives, never its token
        loggingService.observe(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_CHECKING,
                request.getMethod(), request.getRequestURI());
        // Read the Access token; a missing one, or one longer than any real one, counts as missing
        String accessToken = findAccessToken(request);
        // Only a token signed for a stored connection's Access application names a trusted caller
        Optional<CloudflarePosturePrincipal> trustedCaller = findTrustedCaller(accessToken);
        // Authenticate a trusted caller for this chain only, and log the outcome of every request once
        authenticateCaller(request, accessToken, trustedCaller);
        // Record that the request goes on; the chain answers an unauthenticated one 401
        loggingService.observe(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_CHECKED,
                request.getMethod(), request.getRequestURI());
        filterChain.doFilter(request, response);
    }

    /**
     * Purpose:
     * Reads the Access token from the {@link SecurityConstant#CLOUDFLARE_ACCESS_TOKEN_HEADER} header.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param request the posture request
     * @return the token, or null when it is missing, blank or longer than any real one
     */
    private String findAccessToken(HttpServletRequest request) {
        // Record the step
        loggingService.observe(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_ACCESS_TOKEN_READING);
        String accessToken = request.getHeader(SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_HEADER);
        // A missing token, or one longer than any real one, counts as missing, so nothing parses it
        if (accessToken == null || accessToken.isBlank()
                || accessToken.length() > SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_MAX_CHARS) {
            loggingService.observe(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_ACCESS_TOKEN_READ, false);
            return null;
        }
        // Record the outcome, never the token
        loggingService.observe(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_ACCESS_TOKEN_READ, true);
        return accessToken;
    }

    /**
     * Purpose:
     * Gives the caller {@link CloudflareAccessTokenValidator#authenticate} trusts the Access token for.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param accessToken the token, or null when it is missing
     * @return the caller with its connection and organization, empty when the token is missing or not trusted
     */
    private Optional<CloudflarePosturePrincipal> findTrustedCaller(String accessToken) {
        // Record the step
        loggingService.observe(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_CALLER_FINDING);
        // A missing token names no caller and is never handed to the validator
        if (accessToken == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_CALLER_FOUND,
                    false);
            return Optional.empty();
        }
        Optional<CloudflarePosturePrincipal> trustedCaller = cloudflareAccessTokenValidator.authenticate(accessToken);
        // Record whether the token is trusted, never the token or its organization
        loggingService.observe(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_CALLER_FOUND,
                trustedCaller.isPresent());
        return trustedCaller;
    }

    /**
     * Purpose:
     * Authenticates a trusted caller for this chain with the
     * {@link SecurityConstant#AUTHORITY_INTEGRATION_CLOUDFLARE_POSTURE} authority, and logs the outcome of the
     * request: authenticated, token missing or token refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param request       the posture request
     * @param accessToken   the token, or null when it is missing
     * @param trustedCaller the caller the token is trusted for, or empty
     */
    private void authenticateCaller(HttpServletRequest request, String accessToken,
                                    Optional<CloudflarePosturePrincipal> trustedCaller) {
        // Record the step
        loggingService.observe(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_CALLER_AUTHENTICATING);
        // A request without a usable token is a refused access; it stays unauthenticated
        if (accessToken == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_AUTHENTICATION,
                    request.getMethod(), request.getRequestURI(), SecurityLogConstant.OUTCOME_TOKEN_MISSING);
            return;
        }
        // A token no stored connection trusts is a refused access; it stays unauthenticated
        if (trustedCaller.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_AUTHENTICATION,
                    request.getMethod(), request.getRequestURI(), SecurityLogConstant.OUTCOME_TOKEN_REFUSED);
            return;
        }
        // Authenticate for this chain only, with the connection and its organization as the principal
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                trustedCaller.get(), null,
                List.of(new SimpleGrantedAuthority(SecurityConstant.AUTHORITY_INTEGRATION_CLOUDFLARE_POSTURE)));
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), SecurityLogConstant.OUTCOME_AUTHENTICATED);
    }
}
