package com.korur.oba.connect.livekit.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

// 2. Third-party
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.livekit.dto.LiveKitToken;
import com.korur.oba.connect.livekit.mock_data.LiveKitWebhookMocks;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

class LiveKitTokenHelperUnitTest {

    private static final String SECRET = "a-livekit-api-secret-of-at-least-32-bytes";
    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");
    private static final String ROOM = "kazan-voice-3b4c5d6e-7f80-4a91-b2c3-d4e5f6a7b8c9";

    private final LiveKitProperties properties = new LiveKitProperties();
    private LiveKitTokenHelper helper;

    @BeforeEach
    void setUp() {
        properties.setPublicUrl("wss://livekit.example.test");
        properties.setInternalUrl("http://livekit-service:7880");
        properties.setApiKey("kazan-test");
        properties.setApiSecret(SECRET);
        helper = new LiveKitTokenHelper(properties, Clock.fixed(NOW, ZoneOffset.UTC), mock(LoggingService.class));
    }

    @Nested
    @DisplayName("Signing the token a person joins a room with")
    class SignJoinToken {

        @Test
        @DisplayName("A join token is HS256 with the API secret, issued by the API key, for the person and the room")
        void joinGrant_isSignedForThePersonAndTheRoom() throws Exception {
            // Act: sign a join token for ten minutes.
            LiveKitToken token = helper.signJoinToken("user-1", "Ada Lovelace", ROOM, Duration.ofMinutes(10));

            // Assert: the secret signed it, the key issued it, and it holds from now for ten minutes.
            SignedJWT signedToken = SignedJWT.parse(token.token());
            assertThat(signedToken.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.HS256);
            assertThat(signedToken.verify(new MACVerifier(SECRET.getBytes(StandardCharsets.UTF_8)))).isTrue();
            JWTClaimsSet claims = signedToken.getJWTClaimsSet();
            assertThat(claims.getIssuer()).isEqualTo("kazan-test");
            assertThat(claims.getSubject()).isEqualTo("user-1");
            assertThat(claims.getStringClaim("name")).isEqualTo("Ada Lovelace");
            assertThat(claims.getNotBeforeTime().toInstant()).isEqualTo(NOW);
            assertThat(claims.getExpirationTime().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
            assertThat(token.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        }

        @Test
        @DisplayName("A join token may join the room and talk, but neither manage the room nor send data")
        void joinGrant_allowsTalkingOnly() throws Exception {
            // Act: sign a join token for a person without a name.
            LiveKitToken token = helper.signJoinToken("user-1", null, ROOM, Duration.ofMinutes(10));

            // Assert: every permission is written out, and the sources are voice, camera and screen share.
            Map<String, Object> video = SignedJWT.parse(token.token()).getJWTClaimsSet().getJSONObjectClaim("video");
            assertThat(video).containsEntry("room", ROOM)
                    .containsEntry("roomJoin", true)
                    .containsEntry("canPublish", true)
                    .containsEntry("canSubscribe", true)
                    .containsEntry("canPublishData", false)
                    .doesNotContainKey("roomAdmin")
                    .containsEntry("canPublishSources",
                            List.of("microphone", "camera", "screen_share", "screen_share_audio"));
            assertThat(SignedJWT.parse(token.token()).getJWTClaimsSet().getClaim("name")).isNull();
        }

        @Test
        @DisplayName("Nothing is signed with a secret too short for HS256")
        void shortSecret_isRefused() {
            // Arrange: a secret under 32 bytes.
            properties.setApiSecret("too-short");

            // Act and Assert: the integration counts as not configured.
            assertThatThrownBy(() -> helper.signJoinToken("user-1", null, ROOM, Duration.ofMinutes(10)))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "LVK_INT_001");
        }
    }

    @Nested
    @DisplayName("Signing the token of a RoomService call")
    class SignRoomServiceToken {

        @Test
        @DisplayName("A RoomService token names no identity, manages only its room, cannot close it, lasts a minute")
        void roomServiceToken_managesOnlyItsRoom() throws Exception {
            // Act: sign a token for a RoomService call.
            String token = helper.signRoomServiceToken(ROOM);

            // Assert: no subject, admin rights in the one room without joining or closing it, one minute.
            JWTClaimsSet claims = SignedJWT.parse(token).getJWTClaimsSet();
            assertThat(claims.getIssuer()).isEqualTo("kazan-test");
            assertThat(claims.getSubject()).isNull();
            assertThat(claims.getExpirationTime().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(1)));
            assertThat(claims.getJSONObjectClaim("video")).containsEntry("room", ROOM)
                    .containsEntry("roomAdmin", true)
                    .doesNotContainKey("roomCreate")
                    .doesNotContainKey("roomJoin");
        }
    }

    @Nested
    @DisplayName("Signing the token that closes a room")
    class SignRoomCloseToken {

        @Test
        @DisplayName("A close token names no identity, may manage and close only its room and lives one minute")
        void roomCloseToken_closesOnlyItsRoom() throws Exception {
            // Act: sign a token for closing the room.
            String token = helper.signRoomCloseToken(ROOM);

            // Assert: no subject, admin and room creation rights in the one room without joining it, one minute.
            JWTClaimsSet claims = SignedJWT.parse(token).getJWTClaimsSet();
            assertThat(claims.getIssuer()).isEqualTo("kazan-test");
            assertThat(claims.getSubject()).isNull();
            assertThat(claims.getExpirationTime().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(1)));
            assertThat(claims.getJSONObjectClaim("video")).containsEntry("room", ROOM)
                    .containsEntry("roomAdmin", true)
                    .containsEntry("roomCreate", true)
                    .doesNotContainKey("roomJoin");
        }
    }

    @Nested
    @DisplayName("Signing the token that lists the open rooms")
    class SignRoomListToken {

        @Test
        @DisplayName("A room list token may only list rooms: it names no room and manages none")
        void roomListToken_onlyLists() throws Exception {
            // Act
            String token = helper.signRoomListToken();

            // Assert
            JWTClaimsSet claims = SignedJWT.parse(token).getJWTClaimsSet();
            assertThat(claims.getSubject()).isNull();
            assertThat(claims.getExpirationTime().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(1)));
            assertThat(claims.getJSONObjectClaim("video")).containsOnlyKeys("roomList")
                    .containsEntry("roomList", true);
        }
    }

    @Nested
    @DisplayName("Verifying a webhook LiveKit sent")
    class IsWebhookTrusted {

        private final byte[] body = "{\"event\":\"participant_joined\"}".getBytes(StandardCharsets.UTF_8);

        @Test
        @DisplayName("A webhook signed with the secret by the key, unexpired, for this body is trusted")
        void signedWebhook_isTrusted() {
            // Arrange: LiveKit signs the body.
            String token = LiveKitWebhookMocks.sign("kazan-test", SECRET, body, NOW.plusSeconds(300));

            // Act and Assert: it is trusted.
            assertThat(helper.isWebhookTrusted(token, body)).isTrue();
        }

        @Test
        @DisplayName("A webhook signed with another secret is refused")
        void wrongSecret_isRefused() {
            // Arrange: someone signs the body with a secret of their own.
            String token = LiveKitWebhookMocks.sign("kazan-test", "another-secret-of-at-least-32-bytes!!", body,
                    NOW.plusSeconds(300));

            // Act and Assert: it is refused.
            assertThat(helper.isWebhookTrusted(token, body)).isFalse();
        }

        @Test
        @DisplayName("A webhook issued by another key is refused")
        void wrongIssuer_isRefused() {
            // Arrange: the token names another key.
            String token = LiveKitWebhookMocks.sign("other-key", SECRET, body, NOW.plusSeconds(300));

            // Act and Assert: it is refused.
            assertThat(helper.isWebhookTrusted(token, body)).isFalse();
        }

        @Test
        @DisplayName("An expired webhook cannot be replayed")
        void expiredToken_isRefused() {
            // Arrange: the token expired a second ago.
            String token = LiveKitWebhookMocks.sign("kazan-test", SECRET, body, NOW.minusSeconds(1));

            // Act and Assert: it is refused.
            assertThat(helper.isWebhookTrusted(token, body)).isFalse();
        }

        @Test
        @DisplayName("A body changed after signing is refused")
        void alteredBody_isRefused() {
            // Arrange: the token vouches for the original body.
            String token = LiveKitWebhookMocks.sign("kazan-test", SECRET, body, NOW.plusSeconds(300));
            byte[] alteredBody = "{\"event\":\"room_finished\"}".getBytes(StandardCharsets.UTF_8);

            // Act and Assert: another body is refused.
            assertThat(helper.isWebhookTrusted(token, alteredBody)).isFalse();
        }

        @Test
        @DisplayName("A missing or unreadable token is refused")
        void missingToken_isRefused() {
            // Act and Assert: neither is trusted.
            assertThat(helper.isWebhookTrusted(null, body)).isFalse();
            assertThat(helper.isWebhookTrusted("not-a-jwt", body)).isFalse();
        }

        @Test
        @DisplayName("Without the integration no webhook is trusted")
        void notConfigured_isRefused() {
            // Arrange: a correctly signed webhook, then the secret is removed.
            String token = LiveKitWebhookMocks.sign("kazan-test", SECRET, body, NOW.plusSeconds(300));
            properties.setApiSecret("");

            // Act and Assert: it is refused.
            assertThat(helper.isWebhookTrusted(token, body)).isFalse();
        }
    }
}
