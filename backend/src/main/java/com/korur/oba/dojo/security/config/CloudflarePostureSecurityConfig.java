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

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.cloudflare.validator.CloudflareAccessTokenValidator;
import com.korur.oba.dojo.exception.handler.security_layer.CustomAuthenticationEntryPoint;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.filter.CloudflarePostureFilter;

/**
 * Purpose:
 * The security chain of Cloudflare's device posture requests.
 *
 * Bigger picture:
 * Cloudflare has no user session and no Keycloak token: each request is admitted only when the Access token it
 * carries verifies for a stored Cloudflare connection. The matcher names the exact method and path, disjoint from
 * every other chain. The RequiredUserAccess check lets this chain's authentication through only on the
 * integration chain paths.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Configuration
@RequiredArgsConstructor
public class CloudflarePostureSecurityConfig {

    private final CustomAuthenticationEntryPoint customAuthenticationEntryPoint;

    /**
     * Purpose:
     * Builds the posture chain: its matcher, the Access token filter and its authority.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param http                           the security builder
     * @param cloudflareAccessTokenValidator verifies the Access token
     * @param loggingService                 logs each outcome
     * @return the chain
     * @throws Exception when the chain cannot be built
     */
    @Bean
    @Order(1)
    public SecurityFilterChain cloudflarePostureFilterChain(
            HttpSecurity http,
            CloudflareAccessTokenValidator cloudflareAccessTokenValidator,
            LoggingService loggingService) throws Exception {
        // Match only a POST of the posture path, stay stateless, verify the Access token before authorization and
        // answer a request without the posture authority 401
        http
                .securityMatcher(PathPatternRequestMatcher.withDefaults()
                        .matcher(HttpMethod.POST, SecurityConstant.ULAK_CLOUDFLARE_POSTURE_PATH))
                .csrf(csrf -> {
                    csrf.disable();
                })
                .sessionManagement(session -> {
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS);
                })
                .addFilterBefore(new CloudflarePostureFilter(cloudflareAccessTokenValidator, loggingService),
                        AuthorizationFilter.class)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(customAuthenticationEntryPoint))
                .authorizeHttpRequests(auth -> {
                    auth.anyRequest().hasAuthority(SecurityConstant.AUTHORITY_INTEGRATION_CLOUDFLARE_POSTURE);
                });
        // Build the chain
        return http.build();
    }
}
