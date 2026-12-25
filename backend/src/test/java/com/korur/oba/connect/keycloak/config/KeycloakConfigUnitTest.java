package com.korur.oba.connect.keycloak.config;

// 1. Framework-level
import org.springframework.http.client.ReactorClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

// 2. Third-party
import io.netty.channel.ChannelOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import reactor.netty.http.client.HttpClient;
import reactor.netty.http.client.HttpClientConfig;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.time.Clock;

// 4. Internal
import com.korur.oba.connect.keycloak.client.KeycloakRegistrarClient;
import com.korur.oba.connect.keycloak.constant.KeycloakConstant;
import com.korur.oba.connect.keycloak.properties.KeycloakRegistrarProperties;
import com.korur.oba.connect.keycloak.validator.KeycloakRegistrarValidator;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The REST client of the registration token client, which must never carry the client secret or a token to
 * another host and must give up on a login server that hangs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Creating the registration token client")
class KeycloakConfigUnitTest {

    private final LoggingService loggingService = mock(LoggingService.class);
    private final KeycloakConfig config = new KeycloakConfig(loggingService);

    private Object requestFactoryOf(KeycloakRegistrarClient client) {
        RestClient restClient = (RestClient) ReflectionTestUtils.getField(client, "restClient");
        return ReflectionTestUtils.getField(restClient, "clientRequestFactory");
    }

    /**
     * Purpose:
     * Creating the client bean.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Nested
    @DisplayName("Creating the client bean")
    class KeycloakRegistrarClientBean {

        @Test
        @DisplayName("The REST client follows no redirect and uses the configured timeouts")
        void anySettings_followsNoRedirectWithTimeouts() {
            // Arrange
            KeycloakRegistrarProperties properties = new KeycloakRegistrarProperties();
            KeycloakRegistrarValidator validator = new KeycloakRegistrarValidator(properties, Clock.systemUTC(),
                    loggingService);

            // Act
            KeycloakRegistrarClient client = config.keycloakRegistrarClient(RestClient.builder(),
                    JsonMapper.builder().build(), properties, validator);

            // Assert
            Object requestFactory = requestFactoryOf(client);
            assertThat(requestFactory).isInstanceOf(ReactorClientHttpRequestFactory.class);
            HttpClient httpClient = (HttpClient) ReflectionTestUtils.getField(requestFactory, "httpClient");
            HttpClientConfig httpSettings = httpClient.configuration();
            assertThat(httpSettings.followRedirectPredicate()).isNull();
            assertThat(httpSettings.options().get(ChannelOption.CONNECT_TIMEOUT_MILLIS))
                    .isEqualTo((int) KeycloakConstant.CONNECT_TIMEOUT.toMillis());
            assertThat(httpSettings.responseTimeout()).isEqualTo(KeycloakConstant.READ_TIMEOUT);
        }
    }
}
