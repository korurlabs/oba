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
import com.korur.oba.connect.apple.validator.AppleAcmeRequestValidator;
import com.korur.oba.dojo.exception.handler.security_layer.CustomAuthenticationEntryPoint;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.filter.UlakAcmeDirectoryFilter;
import com.korur.oba.dojo.security.filter.UlakAcmeRequestMatchers;

/**
 * Purpose:
 * The security chain of the ACME directory and new-nonce reads of an Apple connection.
 *
 * Bigger picture:
 * A Mac reads these before it has an account key, so the chain admits any caller that names a known
 * connection, and only for these exact methods and paths. It never uses permitAll and the paths are not
 * public: the RequiredUserAccess check lets this chain's authentication through only on the ACME paths.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Configuration
@RequiredArgsConstructor
public class UlakAcmeDirectorySecurityConfig {

    private final CustomAuthenticationEntryPoint customAuthenticationEntryPoint;

    /**
     * Purpose:
     * Builds the directory chain: its matcher, the connection filter and its authority.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param http                      the security builder
     * @param appleAcmeRequestValidator resolves the connection of the path
     * @param loggingService            logs each outcome
     * @return the chain
     * @throws Exception when the chain cannot be built
     */
    @Bean
    @Order(1)
    public SecurityFilterChain ulakAcmeDirectoryFilterChain(
            HttpSecurity http,
            AppleAcmeRequestValidator appleAcmeRequestValidator,
            LoggingService loggingService) throws Exception {
        http
                .securityMatcher(UlakAcmeRequestMatchers.directory())
                .csrf(csrf -> {
                    csrf.disable();
                })
                .sessionManagement(session -> {
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS);
                })
                .addFilterBefore(new UlakAcmeDirectoryFilter(appleAcmeRequestValidator, loggingService),
                        AuthorizationFilter.class)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(customAuthenticationEntryPoint))
                .authorizeHttpRequests(auth -> {
                    auth.anyRequest().hasAuthority(SecurityConstant.AUTHORITY_INTEGRATION_ULAK_ACME_DIRECTORY);
                });
        return http.build();
    }
}
