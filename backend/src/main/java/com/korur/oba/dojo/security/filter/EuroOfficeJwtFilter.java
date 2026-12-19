package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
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
import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.eurooffice.helper.EuroOfficeJwtHelper;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

/**
 * Authenticates a request of the Euro Office editor server on the token in its Authorization header alone.
 * The editor server signs every download and save callback with the secret Oba shares with it and wraps
 * what it signs into the {@link SecurityConstant#EURO_OFFICE_PAYLOAD_CLAIM} claim. Only a request whose
 * token verifies, carries that payload and, unless it is the callback POST, names this very request in the
 * payload's url, gets the {@link SecurityConstant#AUTHORITY_INTEGRATION_EURO_OFFICE} authority; the payload
 * is stored on the request under {@link SecurityConstant#REQUEST_ATTRIBUTE_EURO_OFFICE_PAYLOAD}, so the
 * controller acts only on what was signed. Every other request goes on unauthenticated, and the editor chain
 * answers it with 401. A user session or API token is never read here. This filter is created by the chain
 * in {@link com.korur.oba.dojo.security.config.EuroOfficeSecurityConfig} and is deliberately no Spring bean,
 * so Spring Boot does not also register it for every request.
 */
@RequiredArgsConstructor
public class EuroOfficeJwtFilter extends OncePerRequestFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(EuroOfficeJwtFilter.class);

    private final EuroOfficeProperties properties;
    private final EuroOfficeJwtHelper jwtHelper;
    private final LoggingService loggingService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        // Without the integration no request can be the editor's.
        if (!properties.isConfigured()) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_NOT_CONFIGURED);
            return;
        }
        // The editor server sends its token as a bearer token; nothing else is read.
        String token = selectBearerToken(request);
        if (token == null) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_TOKEN_MISSING);
            return;
        }
        // Only a token the shared secret signed, and not expired, is trusted.
        Optional<Map<String, Object>> claims = jwtHelper.readVerifiedClaims(token);
        if (claims.isEmpty()) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_TOKEN_REFUSED);
            return;
        }
        // What the editor signed sits in its payload claim.
        Map<String, Object> payload = selectEditorPayload(claims.get());
        if (payload == null) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_PAYLOAD_MISSING);
            return;
        }
        // A download token is good for the one address it names, so it cannot fetch another document.
        if (!isRequestNamedByPayload(request, payload)) {
            reject(request, response, filterChain, SecurityLogConstant.OUTCOME_PATH_MISMATCH);
            return;
        }

        // Authenticate the editor server and hand the signed payload to the controller.
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                SecurityConstant.EURO_OFFICE_PRINCIPAL,
                null,
                List.of(new SimpleGrantedAuthority(SecurityConstant.AUTHORITY_INTEGRATION_EURO_OFFICE)));
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        request.setAttribute(SecurityConstant.REQUEST_ATTRIBUTE_EURO_OFFICE_PAYLOAD, payload);
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.EURO_OFFICE_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), request.getRemoteAddr(),
                SecurityLogConstant.OUTCOME_AUTHENTICATED);
        filterChain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain,
                        String outcome) throws ServletException, IOException {
        // A refused editor request is a refused access: the chain answers it with 401.
        loggingService.warn(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.EURO_OFFICE_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), request.getRemoteAddr(), outcome);
        filterChain.doFilter(request, response);
    }

    /**
     * Reads the bearer token of the Authorization header.
     *
     * @return the token, or null when the header is missing or carries no bearer token
     */
    private static String selectBearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(SecurityConstant.AUTHORIZATION_BEARER_PREFIX)) {
            return null;
        }
        String token = header.substring(SecurityConstant.AUTHORIZATION_BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            return null;
        }
        return token;
    }

    /**
     * Unwraps the payload the editor server signed into a header token.
     *
     * @return the payload with its keys as strings, or null when the claim is missing or no JSON object
     */
    private static Map<String, Object> selectEditorPayload(Map<String, Object> claims) {
        Object payloadClaim = claims.get(SecurityConstant.EURO_OFFICE_PAYLOAD_CLAIM);
        if (!(payloadClaim instanceof Map<?, ?> payloadObject)) {
            return null;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : payloadObject.entrySet()) {
            payload.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return payload;
    }

    /**
     * Tells whether the payload names this request. The save callback's payload is the callback itself,
     * which the document's key ties to the document, so a POST passes; every other request is a download
     * and its payload's url must have exactly the raw path of the request.
     */
    private static boolean isRequestNamedByPayload(HttpServletRequest request, Map<String, Object> payload) {
        if (HttpMethod.POST.matches(request.getMethod())) {
            return true;
        }
        if (!(payload.get(SecurityConstant.EURO_OFFICE_PAYLOAD_URL) instanceof String signedUrl)) {
            return false;
        }
        try {
            String signedPath = new URI(signedUrl).getRawPath();
            return request.getRequestURI().equals(signedPath);
        } catch (URISyntaxException exception) {
            // rule-10-no-op -- reason: an unparsable signed url names no request; the caller refuses the
            // request and logs the path mismatch outcome, and the chain answers 401.
            return false;
        }
    }
}
