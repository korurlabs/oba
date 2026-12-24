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
 * {@link CloudflarePosturePrincipal} naming the connection's organization; every other request goes on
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
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        // A missing token, or one longer than any real one, is refused before anything parses it
        String token = request.getHeader(SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_HEADER);
        if (token == null || token.isBlank() || token.length() > SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_MAX_CHARS) {
            refuse(request, response, filterChain, SecurityLogConstant.OUTCOME_TOKEN_MISSING);
            return;
        }
        // Only a token signed for a stored connection's Access application is trusted
        Optional<CloudflarePosturePrincipal> principal = cloudflareAccessTokenValidator.authenticate(token);
        if (principal.isEmpty()) {
            refuse(request, response, filterChain, SecurityLogConstant.OUTCOME_TOKEN_REFUSED);
            return;
        }
        // Authenticate for this chain only, with the connection's organization as the principal
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal.get(), null,
                List.of(new SimpleGrantedAuthority(SecurityConstant.AUTHORITY_INTEGRATION_CLOUDFLARE_POSTURE)));
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), SecurityLogConstant.OUTCOME_AUTHENTICATED);
        filterChain.doFilter(request, response);
    }

    /**
     * Purpose:
     * Logs a refused request with its outcome and passes it on unauthenticated, which the chain answers 401.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private void refuse(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain,
                        String outcome) throws ServletException, IOException {
        // A refused token is a refused access; the token stays out of the log
        loggingService.warn(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.CLOUDFLARE_POSTURE_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), outcome);
        filterChain.doFilter(request, response);
    }
}
