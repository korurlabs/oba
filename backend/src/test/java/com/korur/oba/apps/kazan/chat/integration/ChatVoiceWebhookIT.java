package com.korur.oba.apps.kazan.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.support.TestJwtDecoderConfiguration;

/**
 * The LiveKit webhook through the whole request chain. With LiveKit not configured, as in every test
 * environment, the path deployed for LiveKit's webhook URL lands on its own chain, which refuses every call
 * while there is no secret to verify it with, a user's token included. With LiveKit configured, only a token
 * LiveKit signed for exactly the body sent is accepted, and a body above 64 KiB is refused before it is read.
 */
class ChatVoiceWebhookIT extends AbstractTenantIT {

    private static final String WEBHOOK_PATH = "/kazan/integrations/livekit/webhook";
    private static final MediaType WEBHOOK_TYPE = MediaType.parseMediaType("application/webhook+json");
    private static final String BODY = "{\"event\":\"room_finished\",\"room\":{\"name\":\"kazan-voice-1\"}}";

    @Test
    @DisplayName("Without LiveKit configured a webhook is refused with 401")
    void receiveWebhook_withoutLiveKit_answers401() throws Exception {
        // Act and Assert
        mockMvc.perform(post(WEBHOOK_PATH)
                        .header("Authorization", "eyJhbGciOiJIUzI1NiJ9.e30.c2lnbmF0dXJl")
                        .contentType(WEBHOOK_TYPE)
                        .content(BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A user's token does not open the webhook")
    void receiveWebhook_withUserToken_answers401() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        String userToken = "Bearer " + TestJwtDecoderConfiguration.tokenOf(
                tenant.owner().getUser().getKeycloakId(), tenant.owner().getUser().getEmail());

        // Act and Assert
        mockMvc.perform(post(WEBHOOK_PATH)
                        .header("Authorization", userToken)
                        .contentType(WEBHOOK_TYPE)
                        .content(BODY))
                .andExpect(status().isUnauthorized());
    }

    /**
     * The same chain with LiveKit configured through test properties, and webhooks signed the way LiveKit
     * signs them: an HS256 token issued by the API key that names the base64 SHA-256 of the raw body.
     */
    @Nested
    @TestPropertySource(properties = {
            "oba.integrations.livekit.public-url=wss://livekit.test",
            "oba.integrations.livekit.internal-url=http://livekit.test:7880"
    })
    @DisplayName("With LiveKit configured")
    class ConfiguredLiveKit {

        static final String API_KEY = "test-api-key";
        // Made at run time so that no secret-like value is committed; two UUIDs give the 32 bytes HS256 needs.
        static final String API_SECRET = UUID.randomUUID().toString() + UUID.randomUUID();

        @DynamicPropertySource
        static void liveKitCredentials(DynamicPropertyRegistry registry) {
            registry.add("oba.integrations.livekit.api-key", () -> API_KEY);
            registry.add("oba.integrations.livekit.api-secret", () -> API_SECRET);
        }

        private Tenant tenant;
        private UUID channelId;

        @BeforeEach
        void setUp() throws Exception {
            tenant = newTenant();
            String body = "{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\",\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}";
            RequestPostProcessor admin = jwtOf(tenant.admin().getUser());
            channelId = UUID.fromString(read(mockMvc.perform(in(tenant, post("/kazan/chat/channels"), admin, body))
                    .andExpect(status().isCreated())
                    .andReturn(), "$.data.id"));
        }

        @Test
        @DisplayName("A correctly signed join of a member stores the participant row")
        void receiveWebhook_signedJoinOfMember_answers200AndStoresRow() throws Exception {
            // Arrange
            UUID userId = tenant.member().getUser().getId();
            byte[] body = joinBody(userId, "PA_signed");

            // Act and Assert
            mockMvc.perform(webhook(body, signedToken(body)))
                    .andExpect(status().isOk());
            assertThat(count("SELECT count(*) FROM kazan.chat_voice_participants WHERE channel_id = ? "
                    + "AND user_id = ? AND participant_sid = ?", channelId, userId, "PA_signed")).isEqualTo(1);
        }

        @Test
        @DisplayName("A signed token whose digest does not match the altered body is refused with 401")
        void receiveWebhook_alteredBody_answers401AndStoresNothing() throws Exception {
            // Arrange
            UUID userId = tenant.member().getUser().getId();
            String token = signedToken(joinBody(userId, "PA_signed"));
            byte[] altered = joinBody(userId, "PA_altered");

            // Act and Assert
            mockMvc.perform(webhook(altered, token))
                    .andExpect(status().isUnauthorized());
            assertThat(count("SELECT count(*) FROM kazan.chat_voice_participants WHERE channel_id = ?",
                    channelId)).isZero();
        }

        @Test
        @DisplayName("A user's token is refused with 401 even with LiveKit configured")
        void receiveWebhook_userToken_answers401() throws Exception {
            // Arrange
            byte[] body = joinBody(tenant.member().getUser().getId(), "PA_user");
            String userToken = "Bearer " + TestJwtDecoderConfiguration.tokenOf(
                    tenant.owner().getUser().getKeycloakId(), tenant.owner().getUser().getEmail());

            // Act and Assert
            mockMvc.perform(webhook(body, userToken))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("A body above 64 KiB is refused with 401 even when its token matches")
        void receiveWebhook_bodyOver64KiB_answers401() throws Exception {
            // Arrange
            byte[] body = new byte[64 * 1024 + 1];
            Arrays.fill(body, (byte) ' ');
            byte[] json = BODY.getBytes(StandardCharsets.UTF_8);
            System.arraycopy(json, 0, body, 0, json.length);

            // Act and Assert
            mockMvc.perform(webhook(body, signedToken(body)))
                    .andExpect(status().isUnauthorized());
        }

        private byte[] joinBody(UUID identity, String sid) {
            String json = "{\"id\":\"EV_1\",\"event\":\"participant_joined\","
                    + "\"room\":{\"name\":\"kazan-voice-" + channelId + "\"},"
                    + "\"participant\":{\"sid\":\"" + sid + "\",\"identity\":\"" + identity + "\","
                    + "\"joinedAt\":\"" + Instant.now().getEpochSecond() + "\"}}";
            return json.getBytes(StandardCharsets.UTF_8);
        }

        private MockHttpServletRequestBuilder webhook(byte[] body, String authorization) {
            return post(WEBHOOK_PATH)
                    .header("Authorization", authorization)
                    .contentType(WEBHOOK_TYPE)
                    .content(body);
        }

        private String signedToken(byte[] body) throws Exception {
            String digest = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(body));
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(API_KEY)
                    .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                    .claim("sha256", digest)
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(new MACSigner(API_SECRET.getBytes(StandardCharsets.UTF_8)));
            return jwt.serialize();
        }
    }
}
