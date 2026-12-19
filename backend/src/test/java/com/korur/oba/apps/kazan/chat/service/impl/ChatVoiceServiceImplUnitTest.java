package com.korur.oba.apps.kazan.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 2. Third-party
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceTokenResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelType;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.kazan.chat.mock_data.ChatMocks;
import com.korur.oba.apps.kazan.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.kazan.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

@ExtendWith(MockitoExtension.class)
class ChatVoiceServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

    @Mock
    private ChatChannelQueryService chatChannelQueryService;
    @Mock
    private ChatValidator chatValidator;

    private final LiveKitProperties properties = new LiveKitProperties();
    private final UUID organizationId = UUID.randomUUID();
    private final User user = ChatMocks.user("Ada", "Lovelace");
    private ChatVoiceServiceImpl service;

    @BeforeEach
    void setUp() {
        properties.setPublicUrl("wss://livekit.example.test ");
        properties.setInternalUrl("http://livekit-service:7880");
        properties.setApiKey("kazan-test");
        properties.setApiSecret("a-livekit-api-secret-of-at-least-32-bytes");
        LoggingService loggingService = mock(LoggingService.class);
        LiveKitTokenHelper tokenHelper = new LiveKitTokenHelper(properties, Clock.fixed(NOW, ZoneOffset.UTC),
                loggingService);
        service = new ChatVoiceServiceImpl(chatChannelQueryService, chatValidator, tokenHelper, properties,
                loggingService);
    }

    private ChatChannel voiceChannel() {
        ChatChannel channel = ChatChannel.builder()
                .organizationId(organizationId)
                .name("Talk")
                .type(ChatChannelType.VOICE)
                .visibility(ChatChannelVisibility.PUBLIC)
                .purpose(ChatChannelPurpose.GENERAL)
                .build();
        channel.setId(UUID.randomUUID());
        return channel;
    }

    @Nested
    @DisplayName("Issuing the token to join a voice channel")
    class IssueToken {

        @Test
        @DisplayName("A reader gets the channel's room, as themself and by name, for ten minutes")
        void reader_getsATokenForTheChannelRoom() throws Exception {
            // Arrange: the caller can read a voice channel.
            ChatChannel channel = voiceChannel();
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channel.getId()))
                    .thenReturn(channel);

            // Act: ask for a token.
            ChatVoiceTokenResponse response = service.issueToken(user, organizationId, channel.getId());

            // Assert: the public address, the channel's room, and a token naming the caller in that room.
            assertThat(response.serverUrl()).isEqualTo("wss://livekit.example.test");
            assertThat(response.roomName()).isEqualTo("kazan-voice-" + channel.getId());
            assertThat(response.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
            JWTClaimsSet claims = SignedJWT.parse(response.token()).getJWTClaimsSet();
            assertThat(claims.getSubject()).isEqualTo(user.getId().toString());
            assertThat(claims.getStringClaim("name")).isEqualTo("Ada Lovelace");
            assertThat(claims.getJSONObjectClaim("video")).containsEntry("room", response.roomName())
                    .containsEntry("roomJoin", true);
        }

        @Test
        @DisplayName("A user without a name joins without one, so no email address reaches the media server")
        void userWithoutName_joinsWithoutName() throws Exception {
            // Arrange: the caller has a profile without names.
            ChatChannel channel = voiceChannel();
            user.setProfile(UserProfile.builder().build());
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channel.getId()))
                    .thenReturn(channel);

            // Act: ask for a token.
            ChatVoiceTokenResponse response = service.issueToken(user, organizationId, channel.getId());

            // Assert: the token carries no name.
            assertThat(SignedJWT.parse(response.token()).getJWTClaimsSet().getClaim("name")).isNull();
        }

        @Test
        @DisplayName("A channel the caller cannot read is not found")
        void unreadableChannel_isNotFound() {
            // Arrange: the access check refuses the channel.
            UUID channelId = UUID.randomUUID();
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channelId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND));

            // Act and Assert: the 404 reaches the caller.
            assertThatThrownBy(() -> service.issueToken(user, organizationId, channelId))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("A text channel has no room to join")
        void textChannel_isRefused() {
            // Arrange: the channel is a text channel, which the validator refuses.
            ChatChannel channel = voiceChannel();
            channel.setType(ChatChannelType.TEXT);
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channel.getId()))
                    .thenReturn(channel);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_VOICE))
                    .when(chatValidator).ensureVoiceChannel(channel);

            // Act and Assert: the 422 reaches the caller.
            assertThatThrownBy(() -> service.issueToken(user, organizationId, channel.getId()))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_VOICE.getCode());
        }

        @Test
        @DisplayName("Without LiveKit voice is unavailable and no token is signed")
        void notConfigured_isUnavailable() {
            // Arrange: the validator finds LiveKit not configured.
            ChatChannel channel = voiceChannel();
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channel.getId()))
                    .thenReturn(channel);
            doThrow(new ServiceUnavailableException(ExceptionDomainKazanError.UPS_VOICE_UNAVAILABLE))
                    .when(chatValidator).ensureVoiceConfigured(eq(channel.getId()), any(LiveKitProperties.class));

            // Act and Assert: the 503 reaches the caller.
            assertThatThrownBy(() -> service.issueToken(user, organizationId, channel.getId()))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.UPS_VOICE_UNAVAILABLE.getCode());
        }
    }
}
