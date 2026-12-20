package com.korur.oba.connect.apple.abm.config;

// 1. Framework-level
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.time.Clock;

// 4. Internal
import com.korur.oba.connect.apple.abm.client.AbmClient;
import com.korur.oba.connect.apple.abm.client.AbmHttpTransport;
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Builds the client of Apple's device enrollment service with a REST client of its own: its own
 * timeouts and no redirect, because a redirect would carry the session value to another host. The
 * REST client is not a bean, so no other code picks it up by type. A retry waits on the calling
 * thread, at most the bounded Retry-After.
 */
@Configuration
public class AbmConfig {

    /**
     * Creates the ABM client from Spring Boot's REST client builder, a new instance per injection.
     */
    @Bean
    public AbmClient abmClient(RestClient.Builder restClientBuilder, ObjectMapper objectMapper, Clock clock,
                               LoggingService loggingService) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(AbmConstant.CONNECT_TIMEOUT)
                .withReadTimeout(AbmConstant.READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW);
        RestClient restClient = restClientBuilder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
        AbmHttpTransport transport = new AbmHttpTransport(restClient, objectMapper, clock, loggingService);
        return new AbmClient(transport, objectMapper, clock, wait -> Thread.sleep(wait), loggingService);
    }
}
