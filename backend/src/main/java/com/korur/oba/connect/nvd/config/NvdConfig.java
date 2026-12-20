package com.korur.oba.connect.nvd.config;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.time.Duration;

// 4. Internal
import com.korur.oba.connect.nvd.client.NvdClient;
import com.korur.oba.connect.nvd.constant.NvdConstant;
import com.korur.oba.connect.nvd.properties.NvdProperties;
import com.korur.oba.connect.nvd.validator.NvdCveValidator;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Builds the NVD client with a REST client of its own: it needs its own timeouts and follows no
 * redirect, so an answer can never send the request, and the API key with it, to another host. The
 * REST client is not a bean, so no other code picks it up by type.
 */
@Configuration
public class NvdConfig {

    /**
     * Creates the NVD properties bean.
     *
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = "oba.integrations.nvd")
    public NvdProperties nvdProperties() {
        return new NvdProperties();
    }

    /**
     * Creates the NVD client.
     *
     * @param restClientBuilder Spring Boot's REST client builder, a new instance per injection
     * @param objectMapper      reads NVD's answers
     * @param nvdProperties     the optional API key
     * @param validator         checks what NVD sent
     * @param loggingService    logs each call
     * @return the client
     */
    @Bean
    public NvdClient nvdClient(RestClient.Builder restClientBuilder, ObjectMapper objectMapper,
                               NvdProperties nvdProperties, NvdCveValidator validator, LoggingService loggingService) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(NvdConstant.CONNECT_TIMEOUT)
                .withReadTimeout(NvdConstant.READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW);
        RestClient restClient = restClientBuilder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
        return new NvdClient(restClient, objectMapper, nvdProperties, selectRequestInterval(nvdProperties), validator,
                loggingService);
    }

    /**
     * The spacing of NVD requests the rate limit allows, shorter with an API key.
     *
     * @param nvdProperties the optional API key
     * @return the interval between two requests
     */
    Duration selectRequestInterval(NvdProperties nvdProperties) {
        if (nvdProperties.hasApiKey()) {
            return NvdConstant.REQUEST_INTERVAL_WITH_KEY;
        }
        return NvdConstant.REQUEST_INTERVAL_WITHOUT_KEY;
    }
}
