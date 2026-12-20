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
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.apple.validator.AppleAcmeJwsValidator;
import com.korur.oba.connect.apple.validator.AppleAcmeRequestValidator;
import com.korur.oba.dojo.exception.handler.security_layer.CustomAuthenticationEntryPoint;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.filter.UlakAcmeJwsFilter;
import com.korur.oba.dojo.security.filter.UlakAcmeRequestMatchers;

/**
 * Purpose:
 * The security chain of the signed ACME requests of an Apple connection.
 *
 * Bigger picture:
 * Every ACME request after the directory and new-nonce reads is a JWS signed by the Mac's account key,
 * so this chain admits a POST on an exact signed path only when its JWS verifies against the path
 * connection. Its matcher is disjoint from the directory chain's, so their shared first place never
 * decides which one runs. The RequiredUserAccess check lets this chain's authentication through only
 * on the ACME paths.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Configuration
@RequiredArgsConstructor
public class UlakAcmeSecurityConfig {

    private final CustomAuthenticationEntryPoint customAuthenticationEntryPoint;

    /**
     * Purpose:
     * Builds the signed chain: its matcher, the JWS filter and its authority.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param http                      the security builder
     * @param appleAcmeRequestValidator resolves the connection of the path
     * @param appleAcmeJwsValidator     verifies the JWS
     * @param objectMapper              writes the 413 answer
     * @param loggingService            logs each outcome
     * @return the chain
     * @throws Exception when the chain cannot be built
     */
    @Bean
    @Order(1)
    public SecurityFilterChain ulakAcmeFilterChain(
            HttpSecurity http,
            AppleAcmeRequestValidator appleAcmeRequestValidator,
            AppleAcmeJwsValidator appleAcmeJwsValidator,
            ObjectMapper objectMapper,
            LoggingService loggingService) throws Exception {
        http
                .securityMatcher(UlakAcmeRequestMatchers.signed())
                .csrf(csrf -> {
                    csrf.disable();
                })
                .sessionManagement(session -> {
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS);
                })
                .addFilterBefore(new UlakAcmeJwsFilter(appleAcmeRequestValidator, appleAcmeJwsValidator, objectMapper,
                        loggingService), AuthorizationFilter.class)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(customAuthenticationEntryPoint))
                .authorizeHttpRequests(auth -> {
                    auth.anyRequest().hasAuthority(SecurityConstant.AUTHORITY_INTEGRATION_ULAK_ACME);
                });
        return http.build();
    }
}
