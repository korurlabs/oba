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
import com.korur.oba.connect.eurooffice.helper.EuroOfficeJwtHelper;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.exception.handler.security_layer.CustomAuthenticationEntryPoint;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.filter.EuroOfficeJwtFilter;

/**
 * Security chain of the Euro Office editor server's document download and save callback. The editor server
 * signs its requests with the secret Oba shares with it, an HS256 token the resource server of the main
 * chain in {@link com.korur.oba.dojo.security.config.SecurityConfig} cannot verify, and it has no user
 * session. This chain has no resource server and reads no API token: its own {@link EuroOfficeJwtFilter}
 * turns a verified editor token into the {@link SecurityConstant#AUTHORITY_INTEGRATION_EURO_OFFICE}
 * authority, and every request without it is answered 401. It shares the first place with the other
 * integration chains: the path patterns are disjoint, so no request is matched by two, and all come before
 * the API token and JWT chains.
 */
@Configuration
@RequiredArgsConstructor
public class EuroOfficeSecurityConfig {

    private final CustomAuthenticationEntryPoint customAuthenticationEntryPoint;

    /**
     * Builds the editor chain for {@link SecurityConstant#EURO_OFFICE_PATH_PATTERN}.
     *
     * @param http           the security builder
     * @param properties     tells whether the editor is configured
     * @param jwtHelper      verifies the editor's tokens
     * @param loggingService logs each authentication outcome
     * @return the editor chain
     * @throws Exception when the chain cannot be built
     */
    @Bean
    @Order(1)
    public SecurityFilterChain euroOfficeFilterChain(
            HttpSecurity http,
            EuroOfficeProperties properties,
            EuroOfficeJwtHelper jwtHelper,
            LoggingService loggingService) throws Exception {
        http
                .securityMatcher(SecurityConstant.EURO_OFFICE_PATH_PATTERN)
                .csrf(csrf -> {
                    csrf.disable();
                })
                .sessionManagement(session -> {
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS);
                })
                .addFilterBefore(
                        new EuroOfficeJwtFilter(properties, jwtHelper, loggingService),
                        AuthorizationFilter.class)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(customAuthenticationEntryPoint))
                .authorizeHttpRequests(auth -> {
                    auth.anyRequest().hasAuthority(SecurityConstant.AUTHORITY_INTEGRATION_EURO_OFFICE);
                });
        return http.build();
    }
}
