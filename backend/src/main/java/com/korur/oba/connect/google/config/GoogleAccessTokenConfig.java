package com.korur.oba.connect.google.config;

// 1. Framework-level
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

// 4. Internal
import com.korur.oba.connect.google.client.GoogleAccessTokenProvider;
import com.korur.oba.connect.google.constant.GoogleConstant;
import com.korur.oba.connect.google.properties.GoogleConnectionProperties;
import com.korur.oba.connect.google.validator.GoogleConnectionValidator;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Creates the provider that signs in to Google as the deployment's service account.
 *
 * Bigger picture:
 * The provider gets a REST client of its own with short timeouts and no redirects, so neither an assertion nor a
 * token reaches another host. The REST client is not a bean, so no other code picks it up. The provider exists
 * whether or not the connection is set up; without complete settings it refuses to sign in.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@Configuration
@RequiredArgsConstructor
public class GoogleAccessTokenConfig {

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Creates the provider of access tokens; before it repeats a call it waits on the calling thread.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param restClientBuilder    Spring Boot's REST client builder, a new instance per injection
     * @param objectMapper         reads Google's answers
     * @param properties           the settings of the connection
     * @param validator            checks the settings and every answer
     * @param oidcAssertionService the issuer that signs the assertion
     * @return the provider
     */
    @Bean
    public GoogleAccessTokenProvider googleAccessTokenProvider(RestClient.Builder restClientBuilder,
                                                               ObjectMapper objectMapper,
                                                               GoogleConnectionProperties properties,
                                                               GoogleConnectionValidator validator,
                                                               OidcAssertionService oidcAssertionService) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(GoogleConstant.CONNECT_TIMEOUT)
                .withReadTimeout(GoogleConstant.READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW);
        // Not the detected client: that is Reactor Netty, which logs the full address of a request at DEBUG and
        // with it the service account.
        RestClient restClient = restClientBuilder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(settings))
                .build();
        return new GoogleAccessTokenProvider(restClient, objectMapper, properties, validator, oidcAssertionService,
                wait -> Thread.sleep(wait), loggingService);
    }
}
