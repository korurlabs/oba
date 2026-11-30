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
import com.korur.oba.connect.github.validator.GithubWebhookSignatureValidator;
import com.korur.oba.dojo.exception.handler.security_layer.CustomAuthenticationEntryPoint;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.filter.GithubWebhookSignatureFilter;

/**
 * Security chain of the GitHub webhook. GitHub sends no bearer token at all, only a signature over
 * the body, so the resource server of the main chain in
 * {@link com.korur.oba.dojo.security.config.SecurityConfig} would answer every delivery 401. This
 * chain has no resource server: its own {@link GithubWebhookSignatureFilter} turns a matching
 * signature into the {@link SecurityConstant#AUTHORITY_INTEGRATION_GITHUB} authority, and every
 * request without that authority is answered 401. It shares the first place with the Alertmanager
 * chain: the two path patterns are disjoint, so no request is matched by both, and both come before
 * the API token and JWT chains.
 *
 * The webhook secret is a deployment secret of the App's one installation, with no owning user,
 * expiry or lifecycle, so it is not an API token kind and keeps this chain of its own.
 */
@Configuration
@RequiredArgsConstructor
public class GithubWebhookSecurityConfig {

    private final CustomAuthenticationEntryPoint customAuthenticationEntryPoint;

    /**
     * Builds the webhook chain for {@link SecurityConstant#GITHUB_WEBHOOK_PATH_PATTERN}.
     *
     * @param http               the security builder
     * @param signatureValidator checks the delivery signature
     * @param loggingService     logs each authentication outcome
     * @return the webhook chain
     * @throws Exception when the chain cannot be built
     */
    @Bean
    @Order(1)
    public SecurityFilterChain githubWebhookFilterChain(
            HttpSecurity http,
            GithubWebhookSignatureValidator signatureValidator,
            LoggingService loggingService) throws Exception {
        http
                .securityMatcher(SecurityConstant.GITHUB_WEBHOOK_PATH_PATTERN)
                .csrf(csrf -> {
                    csrf.disable();
                })
                .sessionManagement(session -> {
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS);
                })
                .addFilterBefore(
                        new GithubWebhookSignatureFilter(signatureValidator, loggingService),
                        AuthorizationFilter.class)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(customAuthenticationEntryPoint))
                .authorizeHttpRequests(auth -> {
                    auth.anyRequest().hasAuthority(SecurityConstant.AUTHORITY_INTEGRATION_GITHUB);
                });
        return http.build();
    }
}
