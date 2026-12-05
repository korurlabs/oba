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
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubWebhookPrincipal;
import com.korur.oba.connect.github.validator.GithubWebhookSignatureValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

/**
 * Authenticates a GitHub webhook delivery on its X-Hub-Signature-256 header alone. The signature
 * covers the raw body, so the body is read here, within
 * {@link SecurityConstant#GITHUB_WEBHOOK_MAX_BODY_BYTES}, and the same bytes are served again to the
 * controller through {@link CachedBodyRequest}: what the controller reads is exactly what was signed.
 * Only a delivery whose signature matches becomes a {@link GithubWebhookPrincipal}, carrying the
 * organization of the installation, with the {@link SecurityConstant#AUTHORITY_INTEGRATION_GITHUB}
 * authority; every other request goes on unauthenticated, and the webhook chain answers it with 401.
 * A malformed or missing header is refused before the body is read. This filter is created by the
 * webhook chain in {@link com.korur.oba.dojo.security.config.GithubWebhookSecurityConfig} and is
 * deliberately no Spring bean, so Spring Boot does not also register it for every request.
 */
@RequiredArgsConstructor
public class GithubWebhookSignatureFilter extends OncePerRequestFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubWebhookSignatureFilter.class);

    private final GithubWebhookSignatureValidator signatureValidator;
    private final LoggingService loggingService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        if (!signatureValidator.isConfigured()) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_NOT_CONFIGURED);
            return;
        }
        String signature = request.getHeader(GithubConstant.HEADER_SIGNATURE_256);
        if (!signatureValidator.isWellFormed(signature)) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_SIGNATURE_MISSING);
            return;
        }
        byte[] body = readBodyWithinLimit(request);
        if (body == null) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_BODY_TOO_LARGE);
            return;
        }
        Optional<UUID> organizationId = signatureValidator.resolveOrganizationId(signature, body);
        if (organizationId.isEmpty()) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_SIGNATURE_MISMATCH);
            return;
        }

        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                new GithubWebhookPrincipal(organizationId.get()),
                null,
                List.of(new SimpleGrantedAuthority(SecurityConstant.AUTHORITY_INTEGRATION_GITHUB)));
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        log(request, SecurityLogConstant.OUTCOME_AUTHENTICATED);
        filterChain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain,
                        String outcome) throws ServletException, IOException {
        log(request, outcome);
        filterChain.doFilter(request, response);
    }

    private void log(HttpServletRequest request, String outcome) {
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.GITHUB_WEBHOOK_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), request.getRemoteAddr(),
                request.getHeader(GithubConstant.HEADER_DELIVERY), outcome);
    }

    /**
     * Reads the body when it fits the limit, refusing a declared length above it before reading.
     *
     * @return the body, or null when it is larger than the limit
     */
    private static byte[] readBodyWithinLimit(HttpServletRequest request) throws IOException {
        int maxBytes = SecurityConstant.GITHUB_WEBHOOK_MAX_BODY_BYTES;
        if (request.getContentLengthLong() > maxBytes) {
            return null;
        }
        try (InputStream input = request.getInputStream()) {
            byte[] body = input.readNBytes(maxBytes + 1);
            return body.length > maxBytes ? null : body;
        }
    }
}
