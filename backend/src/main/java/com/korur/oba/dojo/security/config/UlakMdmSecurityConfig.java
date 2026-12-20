package com.korur.oba.dojo.security.config;

// 1. Framework-level
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.apple.validator.AppleMdmRequestValidator;
import com.korur.oba.connect.apple.validator.AppleMdmSignatureValidator;
import com.korur.oba.dojo.exception.handler.security_layer.CustomAuthenticationEntryPoint;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.filter.UlakMdmSignatureFilter;

/**
 * Purpose:
 * The security chain of a managed Mac's check-in and connect.
 *
 * Bigger picture:
 * A Mac has no user session: each check-in and connect is admitted only when its Mdm-Signature verifies
 * against an enrollment of the Apple connection in its path. The matchers name the exact method and paths
 * with one wildcard for the connection segment. The RequiredUserAccess check lets this chain's authentication
 * through only on the integration chain paths.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Configuration
@RequiredArgsConstructor
public class UlakMdmSecurityConfig {

    private final CustomAuthenticationEntryPoint customAuthenticationEntryPoint;

    /**
     * Purpose:
     * Builds the device chain: its matcher, the signature filter and its authority.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param http                       the security builder
     * @param appleMdmRequestValidator   resolves the connection of the path
     * @param appleMdmSignatureValidator verifies the signature
     * @param objectMapper               writes the 413 answer
     * @param loggingService             logs each outcome
     * @return the chain
     * @throws Exception when the chain cannot be built
     */
    @Bean
    @Order(1)
    public SecurityFilterChain ulakMdmFilterChain(
            HttpSecurity http,
            AppleMdmRequestValidator appleMdmRequestValidator,
            AppleMdmSignatureValidator appleMdmSignatureValidator,
            ObjectMapper objectMapper,
            LoggingService loggingService) throws Exception {
        http
                .securityMatcher(new OrRequestMatcher(
                        PathPatternRequestMatcher.withDefaults()
                                .matcher(HttpMethod.PUT, SecurityConstant.ULAK_MDM_CHECKIN_PATH),
                        PathPatternRequestMatcher.withDefaults()
                                .matcher(HttpMethod.PUT, SecurityConstant.ULAK_MDM_CONNECT_PATH)))
                .csrf(csrf -> {
                    csrf.disable();
                })
                .sessionManagement(session -> {
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS);
                })
                .addFilterBefore(new UlakMdmSignatureFilter(appleMdmRequestValidator, appleMdmSignatureValidator,
                                objectMapper, loggingService),
                        AuthorizationFilter.class)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(customAuthenticationEntryPoint))
                .authorizeHttpRequests(auth -> {
                    auth.anyRequest().hasAuthority(SecurityConstant.AUTHORITY_INTEGRATION_ULAK_DEVICE);
                });
        return http.build();
    }
}
