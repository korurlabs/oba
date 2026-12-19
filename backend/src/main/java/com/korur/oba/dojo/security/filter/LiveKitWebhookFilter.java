package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.http.HttpHeaders;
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

// 4. Internal
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

/**
 * Authenticates a LiveKit webhook on the token in its Authorization header alone. LiveKit signs each webhook
 * with the API secret and names the SHA-256 of the body in the token, so the body is read here, within
 * {@link SecurityConstant#LIVEKIT_WEBHOOK_MAX_BODY_BYTES}, and the same bytes are served again to the
 * controller through {@link CachedBodyRequest}: what the controller reads is exactly what was signed. Only a
 * verified webhook gets the {@link SecurityConstant#AUTHORITY_INTEGRATION_LIVEKIT} authority; every other
 * request goes on unauthenticated, and the webhook chain answers it with 401. This filter is created by the
 * chain in {@link com.korur.oba.dojo.security.config.LiveKitWebhookSecurityConfig} and is deliberately no
 * Spring bean, so Spring Boot does not also register it for every request.
 */
@RequiredArgsConstructor
public class LiveKitWebhookFilter extends OncePerRequestFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(LiveKitWebhookFilter.class);

    private final LiveKitProperties properties;
    private final LiveKitTokenHelper tokenHelper;
    private final LoggingService loggingService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        // Without the integration no request can be LiveKit's.
        if (!properties.isConfigured()) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_NOT_CONFIGURED);
            return;
        }
        // LiveKit sends the bare token; a bearer prefix is accepted as well.
        String token = selectToken(request);
        if (token == null) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_TOKEN_MISSING);
            return;
        }
        byte[] body = readBodyWithinLimit(request);
        if (body == null) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_BODY_TOO_LARGE);
            return;
        }
        // Only a token the shared secret signed for this very body is trusted.
        if (!tokenHelper.isWebhookTrusted(token, body)) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_TOKEN_REFUSED);
            return;
        }

        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                SecurityConstant.LIVEKIT_PRINCIPAL,
                null,
                List.of(new SimpleGrantedAuthority(SecurityConstant.AUTHORITY_INTEGRATION_LIVEKIT)));
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.LIVEKIT_WEBHOOK_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), request.getRemoteAddr(),
                SecurityLogConstant.OUTCOME_AUTHENTICATED);
        filterChain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain,
                        String outcome) throws ServletException, IOException {
        // A refused webhook is a refused access: the chain answers it with 401.
        loggingService.warn(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.LIVEKIT_WEBHOOK_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), request.getRemoteAddr(), outcome);
        filterChain.doFilter(request, response);
    }

    /**
     * Reads the token of the Authorization header, with or without a bearer prefix.
     *
     * @return the token, or null when the header is missing or blank
     */
    private static String selectToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null) {
            return null;
        }
        String token = header.trim();
        if (token.startsWith(SecurityConstant.AUTHORIZATION_BEARER_PREFIX)) {
            token = token.substring(SecurityConstant.AUTHORIZATION_BEARER_PREFIX.length()).trim();
        }
        if (token.isEmpty()) {
            return null;
        }
        return token;
    }

    /**
     * Reads the body when it fits the limit, refusing a declared length above it before reading.
     *
     * @return the body, or null when it is larger than the limit
     */
    private static byte[] readBodyWithinLimit(HttpServletRequest request) throws IOException {
        int maxBytes = SecurityConstant.LIVEKIT_WEBHOOK_MAX_BODY_BYTES;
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
}
