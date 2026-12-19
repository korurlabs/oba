package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

// 4. Internal
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.mock_data.LiveKitWebhookMocks;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

class LiveKitWebhookFilterUnitTest {

    private static final String SECRET = "a-livekit-api-secret-of-at-least-32-bytes";
    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");
    private static final String PATH = "/kazan/integrations/livekit/webhook";
    private static final byte[] BODY = "{\"event\":\"participant_joined\"}".getBytes(StandardCharsets.UTF_8);

    private final LoggingService loggingService = mock(LoggingService.class);
    private final LiveKitProperties properties = new LiveKitProperties();

    private MockHttpServletResponse response;
    private MockFilterChain chain;
    private LiveKitWebhookFilter filter;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        properties.setPublicUrl("wss://livekit.example.test");
        properties.setInternalUrl("http://livekit-service:7880");
        properties.setApiKey("kazan-test");
        properties.setApiSecret(SECRET);
        LiveKitTokenHelper tokenHelper = new LiveKitTokenHelper(properties, Clock.fixed(NOW, ZoneOffset.UTC),
                loggingService);
        filter = new LiveKitWebhookFilter(properties, tokenHelper, loggingService);
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest webhook(byte[] body, String authorization) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        request.setContentType("application/webhook+json");
        request.setContent(body);
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        return request;
    }

    private void assertRefused(String outcome) {
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(loggingService).warn(any(), eq(LogLayer.FILTER),
                eq(SecurityLogConstant.LIVEKIT_WEBHOOK_AUTHENTICATION), eq("POST"), eq(PATH),
                any(), eq(outcome));
    }

    @Nested
    @DisplayName("Authenticating a LiveKit webhook")
    class DoFilter {

        @Test
        @DisplayName("A webhook signed for its body is authenticated and the controller reads the same bytes")
        void signedWebhook_isAuthenticated() throws Exception {
            // Arrange: LiveKit sends the bare token.
            String token = LiveKitWebhookMocks.sign("kazan-test", SECRET, BODY, NOW.plusSeconds(300));

            // Act: run the filter.
            filter.doFilter(webhook(BODY, token), response, chain);

            // Assert: the LiveKit authority is granted and the body is served again unchanged.
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThat(authentication.getPrincipal()).isEqualTo(SecurityConstant.LIVEKIT_PRINCIPAL);
            assertThat(authentication.getAuthorities()).extracting("authority")
                    .containsExactly(SecurityConstant.AUTHORITY_INTEGRATION_LIVEKIT);
            assertThat(chain.getRequest().getInputStream().readAllBytes()).isEqualTo(BODY);
        }

        @Test
        @DisplayName("A bearer prefix in front of the token is accepted")
        void bearerToken_isAuthenticated() throws Exception {
            // Arrange: the token comes as a bearer token.
            String token = LiveKitWebhookMocks.sign("kazan-test", SECRET, BODY, NOW.plusSeconds(300));

            // Act: run the filter.
            filter.doFilter(webhook(BODY, "Bearer " + token), response, chain);

            // Assert: it is authenticated.
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        }

        @Test
        @DisplayName("A webhook without a token goes on unauthenticated")
        void missingToken_isRefused() throws Exception {
            // Act: run the filter without the header.
            filter.doFilter(webhook(BODY, null), response, chain);

            // Assert: refused for the missing token.
            assertRefused(SecurityLogConstant.OUTCOME_TOKEN_MISSING);
        }

        @Test
        @DisplayName("A body changed after signing goes on unauthenticated")
        void alteredBody_isRefused() throws Exception {
            // Arrange: the token vouches for another body.
            String token = LiveKitWebhookMocks.sign("kazan-test", SECRET, BODY, NOW.plusSeconds(300));
            byte[] alteredBody = "{\"event\":\"room_finished\"}".getBytes(StandardCharsets.UTF_8);

            // Act: run the filter.
            filter.doFilter(webhook(alteredBody, token), response, chain);

            // Assert: refused for the token.
            assertRefused(SecurityLogConstant.OUTCOME_TOKEN_REFUSED);
        }

        @Test
        @DisplayName("A body of exactly 64 KiB is read whole and one byte more is refused before the token is checked")
        void bodyAboveLimit_isRefused() throws Exception {
            // Arrange: a body at the limit is signed and passes; one a byte larger does not.
            byte[] atLimit = new byte[SecurityConstant.LIVEKIT_WEBHOOK_MAX_BODY_BYTES];
            byte[] aboveLimit = new byte[SecurityConstant.LIVEKIT_WEBHOOK_MAX_BODY_BYTES + 1];
            String atLimitToken = LiveKitWebhookMocks.sign("kazan-test", SECRET, atLimit, NOW.plusSeconds(300));
            String aboveLimitToken = LiveKitWebhookMocks.sign("kazan-test", SECRET, aboveLimit, NOW.plusSeconds(300));

            // Act: run the filter on both.
            filter.doFilter(webhook(atLimit, atLimitToken), response, chain);
            Authentication atLimitAuthentication = SecurityContextHolder.getContext().getAuthentication();
            SecurityContextHolder.clearContext();
            filter.doFilter(webhook(aboveLimit, aboveLimitToken), new MockHttpServletResponse(),
                    new MockFilterChain());

            // Assert: the body at the limit is authenticated, the larger one is refused for its size.
            assertThat(atLimitAuthentication).isNotNull();
            assertRefused(SecurityLogConstant.OUTCOME_BODY_TOO_LARGE);
        }

        @Test
        @DisplayName("Without the integration no webhook is authenticated")
        void notConfigured_isRefused() throws Exception {
            // Arrange: a correctly signed webhook, and no secret configured.
            String token = LiveKitWebhookMocks.sign("kazan-test", SECRET, BODY, NOW.plusSeconds(300));
            properties.setApiSecret("");

            // Act: run the filter.
            filter.doFilter(webhook(BODY, token), response, chain);

            // Assert: refused as not configured.
            assertRefused(SecurityLogConstant.OUTCOME_NOT_CONFIGURED);
        }
    }
}
