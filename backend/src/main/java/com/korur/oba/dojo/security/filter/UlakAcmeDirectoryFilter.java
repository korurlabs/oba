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
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakAcmeDirectoryPrincipal;
import com.korur.oba.connect.apple.validator.AppleAcmeRequestValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

/**
 * Purpose:
 * Admits an ACME directory or new-nonce request that names a known Apple connection.
 *
 * Bigger picture:
 * These reads come before the Mac has a key, so nothing can be proven; the filter only fixes the
 * connection and its organization, whose URLs and nonces the controller serves. It reads no body. An
 * unknown connection continues unauthenticated, so the chain answers 401 and never 404.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@RequiredArgsConstructor
public class UlakAcmeDirectoryFilter extends OncePerRequestFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakAcmeDirectoryFilter.class);

    private final AppleAcmeRequestValidator appleAcmeRequestValidator;
    private final LoggingService loggingService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        // The connection in the path decides the organization; nothing else may.
        Optional<AppleDeviceConnection> connection =
                appleAcmeRequestValidator.resolveConnection(request.getRequestURI());
        // A known connection authenticates the request for this chain only.
        String outcome = authenticate(connection);
        // Record the outcome without any request content.
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.ULAK_ACME_AUTHENTICATION,
                request.getMethod(), request.getRequestURI(), outcome);
        // Pass on; without an authentication the chain answers 401.
        filterChain.doFilter(request, response);
    }

    private static String authenticate(Optional<AppleDeviceConnection> connection) {
        if (connection.isEmpty()) {
            return SecurityLogConstant.OUTCOME_CONNECTION_UNKNOWN;
        }
        UlakAcmeDirectoryPrincipal principal =
                new UlakAcmeDirectoryPrincipal(connection.get().organizationId(), connection.get().id());
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, null,
                List.of(new SimpleGrantedAuthority(SecurityConstant.AUTHORITY_INTEGRATION_ULAK_ACME_DIRECTORY)));
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        return SecurityLogConstant.OUTCOME_AUTHENTICATED;
    }
}
