package com.korur.oba.connect.keycloak.config;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.keycloak.client.KeycloakRegistrarClient;
import com.korur.oba.connect.keycloak.constant.KeycloakConstant;
import com.korur.oba.connect.keycloak.constant.config.KeycloakConfigLogConstant;
import com.korur.oba.connect.keycloak.properties.KeycloakRegistrarProperties;
import com.korur.oba.connect.keycloak.validator.KeycloakRegistrarValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Creates the client that asks the login server for the registration tokens of Macs.
 *
 * Bigger picture:
 * The client gets a REST client of its own with short timeouts and no redirects, so an answer can never send
 * the client secret or a token to another host. The REST client is not a bean, so no other code picks it up.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Configuration
@RequiredArgsConstructor
public class KeycloakConfig {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KeycloakConfig.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Creates the properties bean of the service account.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = KeycloakConstant.PROPERTIES_PREFIX)
    public KeycloakRegistrarProperties keycloakRegistrarProperties() {
        return new KeycloakRegistrarProperties();
    }

    /**
     * Purpose:
     * Creates the registration token client and logs whether it can be used.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param restClientBuilder Spring Boot's REST client builder, a new instance per injection
     * @param objectMapper      reads Keycloak's answers
     * @param properties        the service account
     * @param validator         checks the settings and every answer
     * @return the client
     */
    @Bean
    public KeycloakRegistrarClient keycloakRegistrarClient(RestClient.Builder restClientBuilder,
                                                           ObjectMapper objectMapper,
                                                           KeycloakRegistrarProperties properties,
                                                           KeycloakRegistrarValidator validator) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, KeycloakConfigLogConstant.CREATING_CLIENT);
        // Say at startup what is missing, so a half-set configuration shows before the first Mac waits for it.
        logRegistrarState(properties);
        // A redirect could carry the secret or a token to another host, so none is followed.
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(KeycloakConstant.CONNECT_TIMEOUT)
                .withReadTimeout(KeycloakConstant.READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW);
        RestClient restClient = restClientBuilder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
        KeycloakRegistrarClient client = new KeycloakRegistrarClient(restClient, objectMapper, properties, validator,
                loggingService);
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, KeycloakConfigLogConstant.CLIENT_CREATED);
        return client;
    }

    private void logRegistrarState(KeycloakRegistrarProperties properties) {
        List<String> missingKeys = properties.findMissingKeys();
        // Complete settings: tokens can be requested.
        if (missingKeys.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, KeycloakConfigLogConstant.REGISTRAR_ENABLED);
            return;
        }
        // No setting at all is a server without the Korur login, not a mistake.
        if (properties.isUnused()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, KeycloakConfigLogConstant.REGISTRAR_DISABLED);
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.CONFIG, KeycloakConfigLogConstant.REGISTRAR_INCOMPLETE, missingKeys);
    }
}
