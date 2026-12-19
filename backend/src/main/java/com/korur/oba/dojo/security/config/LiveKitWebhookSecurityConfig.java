package com.korur.oba.dojo.security.config;

// 1. Framework-level
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.handler.security_layer.CustomAuthenticationEntryPoint;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.filter.LiveKitWebhookFilter;

/**
 * Security chain of the LiveKit media server's webhooks. LiveKit signs each webhook with the API secret Oba
 * shares with it, an HS256 token the resource server of the main chain in
 * {@link com.korur.oba.dojo.security.config.SecurityConfig} cannot verify, and it has no user session. This
 * chain has no resource server and reads no API token: its own {@link LiveKitWebhookFilter} turns a token
 * verified for its body into the {@link SecurityConstant#AUTHORITY_INTEGRATION_LIVEKIT} authority, and every
 * request without it is answered 401. It shares the first place with the other
 * integration chains: the path patterns are disjoint, so no request is matched by two, and all come before
 * the API token and JWT chains.
 */
@Configuration
@RequiredArgsConstructor
public class LiveKitWebhookSecurityConfig {

    private final CustomAuthenticationEntryPoint customAuthenticationEntryPoint;

    /**
     * Builds the webhook chain for {@link SecurityConstant#LIVEKIT_WEBHOOK_PATH_PATTERN}.
     *
     * @param http           the security builder
     * @param properties     tells whether LiveKit is configured
     * @param tokenHelper    verifies the webhooks' tokens
     * @param loggingService logs each authentication outcome
     * @return the webhook chain
     * @throws Exception when the chain cannot be built
     */
    @Bean
    @Order(1)
    public SecurityFilterChain liveKitWebhookFilterChain(
            HttpSecurity http,
            LiveKitProperties properties,
            LiveKitTokenHelper tokenHelper,
            LoggingService loggingService) throws Exception {
        http
                .securityMatcher(SecurityConstant.LIVEKIT_WEBHOOK_PATH_PATTERN)
                .csrf(csrf -> {
                    csrf.disable();
                })
                .sessionManagement(session -> {
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS);
                })
                .addFilterBefore(
                        new LiveKitWebhookFilter(properties, tokenHelper, loggingService),
                        AuthorizationFilter.class)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(customAuthenticationEntryPoint))
                .authorizeHttpRequests(auth -> {
                    auth.anyRequest().hasAuthority(SecurityConstant.AUTHORITY_INTEGRATION_LIVEKIT);
                });
        return http.build();
    }
}
