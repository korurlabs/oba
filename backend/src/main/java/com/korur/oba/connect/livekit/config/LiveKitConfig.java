package com.korur.oba.connect.livekit.config;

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

// 3. Java SDK
import java.time.Clock;

// 4. Internal
import com.korur.oba.connect.livekit.client.LiveKitRoomClient;
import com.korur.oba.connect.livekit.constant.LiveKitConstant;
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.livekit.constant.config.LiveKitConfigLogConstant.*;

/**
 * Configuration of the LiveKit integration.
 *
 * The beans exist whether or not the keys are set, so callers can always ask
 * {@link LiveKitProperties#isConfigured}; while it answers false no token is signed and RoomService is not
 * called. The REST client is built here and is no bean, because the media server needs its own timeouts and
 * must not be followed through a redirect, and no other code should pick it up by type.
 */
@Configuration
@RequiredArgsConstructor
public class LiveKitConfig {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(LiveKitConfig.class);

    private final LoggingService loggingService;

    /**
     * Creates the LiveKit properties bean.
     *
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = LiveKitConstant.PROPERTIES_PREFIX)
    public LiveKitProperties liveKitProperties() {
        return new LiveKitProperties();
    }

    /**
     * Creates the helper that signs LiveKit tokens and logs whether the integration is on.
     *
     * @param properties the media server's configuration
     * @param clock      the application clock
     * @return the helper
     */
    @Bean
    public LiveKitTokenHelper liveKitTokenHelper(LiveKitProperties properties, Clock clock) {
        // Say at startup whether voice works, so a missing key shows before the first refusal.
        if (properties.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, INTEGRATION_ENABLED);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, INTEGRATION_DISABLED, LiveKitConstant.MIN_SECRET_BYTES);
        }
        return new LiveKitTokenHelper(properties, clock, loggingService);
    }

    /**
     * Creates the RoomService client.
     *
     * @param restClientBuilder Spring Boot's REST client builder, a new instance per injection
     * @param properties        the media server's configuration
     * @param tokenHelper       the helper that signs each call's token
     * @return the client
     */
    @Bean
    public LiveKitRoomClient liveKitRoomClient(RestClient.Builder restClientBuilder, LiveKitProperties properties,
                                               LiveKitTokenHelper tokenHelper) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(LiveKitConstant.CONNECT_TIMEOUT)
                .withReadTimeout(LiveKitConstant.READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW);
        RestClient restClient = restClientBuilder
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
        return new LiveKitRoomClient(restClient, properties, tokenHelper, loggingService);
    }
}
