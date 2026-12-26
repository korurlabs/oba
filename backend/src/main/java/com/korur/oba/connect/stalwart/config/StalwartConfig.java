package com.korur.oba.connect.stalwart.config;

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
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

// 4. Internal
import com.korur.oba.connect.stalwart.client.StalwartCalendarClient;
import com.korur.oba.connect.stalwart.client.StalwartFileClient;
import com.korur.oba.connect.stalwart.client.StalwartJmapClient;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.client.StalwartMailWriteClient;
import com.korur.oba.connect.stalwart.client.StalwartManagementClient;
import com.korur.oba.connect.stalwart.client.StalwartSubmissionClient;
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.config.StalwartConfigLogConstant.*;

/**
 * Configuration of the Stalwart integration.
 *
 * The beans exist whether or not a server is set, so callers can always ask
 * {@link StalwartProperties#isConfigured}. The REST client is built here and is no bean: it carries the user's
 * token, so it must not follow a redirect to another host, and no other code should pick it up by type.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Configuration
@RequiredArgsConstructor
public class StalwartConfig {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartConfig.class);

    private final LoggingService loggingService;

    /**
     * Creates the Stalwart properties bean.
     *
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = StalwartConstant.PROPERTIES_PREFIX)
    public StalwartProperties stalwartProperties() {
        return new StalwartProperties();
    }

    /**
     * Creates the JMAP client and logs whether there is a mail server.
     *
     * @param restClientBuilder Spring Boot's REST client builder, a new instance per injection
     * @param properties        the mail server's settings
     * @return the client
     */
    @Bean
    public StalwartJmapClient stalwartJmapClient(RestClient.Builder restClientBuilder, StalwartProperties properties) {
        // Say at startup whether mail works, so a missing address shows before the first refusal
        logWhetherConfigured(properties);
        return new StalwartJmapClient(buildRestClient(restClientBuilder), properties, loggingService);
    }

    private void logWhetherConfigured(StalwartProperties properties) {
        // Without an address every mail request is refused, which is right for an installation without mail
        if (properties.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, INTEGRATION_ENABLED);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, INTEGRATION_DISABLED);
        }
    }

    /**
     * Creates the mail client.
     *
     * @param stalwartJmapClient sends the methods
     * @param objectMapper       the application's JSON mapper
     * @return the client
     */
    @Bean
    public StalwartMailClient stalwartMailClient(StalwartJmapClient stalwartJmapClient, ObjectMapper objectMapper) {
        // JMAP lets a server leave out a field that has its default, such as whether a text was cut
        ObjectMapper lenientMapper = objectMapper.rebuild()
                .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .build();
        return new StalwartMailClient(stalwartJmapClient, lenientMapper, loggingService);
    }

    /**
     * Creates the client that changes mail.
     *
     * @param stalwartJmapClient sends the methods
     * @return the client
     */
    @Bean
    public StalwartMailWriteClient stalwartMailWriteClient(StalwartJmapClient stalwartJmapClient) {
        return new StalwartMailWriteClient(stalwartJmapClient, loggingService);
    }

    /**
     * Creates the client that writes and sends mail.
     *
     * @param stalwartJmapClient sends the methods
     * @param objectMapper       reads their answers
     * @return the client
     */
    @Bean
    public StalwartSubmissionClient stalwartSubmissionClient(StalwartJmapClient stalwartJmapClient,
                                                             ObjectMapper objectMapper) {
        return new StalwartSubmissionClient(stalwartJmapClient, objectMapper, loggingService);
    }

    /**
     * Creates the calendar client.
     *
     * @param stalwartJmapClient sends the methods
     * @param objectMapper       reads their answers
     * @return the client
     */
    @Bean
    public StalwartCalendarClient stalwartCalendarClient(StalwartJmapClient stalwartJmapClient,
                                                         ObjectMapper objectMapper) {
        return new StalwartCalendarClient(stalwartJmapClient, objectMapper, loggingService);
    }

    /**
     * Creates the client that manages accounts.
     *
     * @param stalwartJmapClient sends the methods
     * @param properties         the mail server's settings
     * @return the client
     */
    @Bean
    public StalwartManagementClient stalwartManagementClient(StalwartJmapClient stalwartJmapClient,
                                                             StalwartProperties properties) {
        return new StalwartManagementClient(stalwartJmapClient, properties, loggingService);
    }

    /**
     * Creates the file client.
     *
     * @param restClientBuilder Spring Boot's REST client builder, a new instance per injection
     * @param properties        the mail server's settings
     * @return the client
     */
    @Bean
    public StalwartFileClient stalwartFileClient(RestClient.Builder restClientBuilder, StalwartProperties properties) {
        return new StalwartFileClient(buildRestClient(restClientBuilder), properties, loggingService);
    }

    private RestClient buildRestClient(RestClient.Builder restClientBuilder) {
        // A server that hangs may not hold a request for long, and a redirect may not carry the token elsewhere
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(StalwartConstant.CONNECT_TIMEOUT)
                .withReadTimeout(StalwartConstant.READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW);
        return restClientBuilder
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
    }
}
