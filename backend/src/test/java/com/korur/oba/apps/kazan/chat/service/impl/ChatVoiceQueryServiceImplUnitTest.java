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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceChannelStateResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatVoiceParticipant;
import com.korur.oba.apps.kazan.chat.mapper.ChatVoiceParticipantMapper;
import com.korur.oba.apps.kazan.chat.mock_data.ChatMocks;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatVoiceParticipantRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ChatVoiceQueryServiceImplUnitTest {

    @Mock
    private ChatChannelRepository chatChannelRepository;
    @Mock
    private ChatVoiceParticipantRepository chatVoiceParticipantRepository;
    @Mock
    private ChatVoiceParticipantMapper chatVoiceParticipantMapper;

    private final UUID organizationId = UUID.randomUUID();
    private final User user = ChatMocks.user("Ada", "Lovelace");
    private ChatVoiceQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ChatVoiceQueryServiceImpl(chatChannelRepository, chatVoiceParticipantRepository,
                chatVoiceParticipantMapper, new LoggingService());
    }

    @Nested
    @DisplayName("Listing who is in each voice channel the caller can read")
    class ListParticipants {

        @Test
        @DisplayName("Only the participants of channels the caller can read are mapped")
        void readableChannels_areTheScope() {
            // Arrange: the caller reads one channel, which has a participant.
            UUID channelId = UUID.randomUUID();
            ChatVoiceParticipant participant = ChatVoiceParticipant.builder()
                    .channelId(channelId)
                    .organizationId(organizationId)
                    .userId(user.getId())
                    .participantSid("PA_1")
                    .joinedAt(Instant.parse("2026-12-19T10:00:00Z"))
                    .build();
            List<ChatVoiceChannelStateResponse> states = List.of(ChatVoiceChannelStateResponse.builder()
                    .channelId(channelId)
                    .participants(List.of())
                    .build());
            when(chatChannelRepository.findReadableChannelIds(organizationId, user.getId()))
                    .thenReturn(List.of(channelId));
            when(chatVoiceParticipantRepository.findByChannelIdInOrderByJoinedAtAscUserIdAsc(List.of(channelId)))
                    .thenReturn(List.of(participant));
            when(chatVoiceParticipantMapper.toChannelStateResponses(List.of(participant))).thenReturn(states);

            // Act
            List<ChatVoiceChannelStateResponse> result = service.listParticipants(user, organizationId);

            // Assert: the mapper's states, built from the readable channels' rows.
            assertThat(result).isEqualTo(states);
        }

        @Test
        @DisplayName("A caller who reads no channel gets an empty list without reading participants")
        void noReadableChannel_isEmpty() {
            // Arrange
            when(chatChannelRepository.findReadableChannelIds(organizationId, user.getId())).thenReturn(List.of());
            when(chatVoiceParticipantMapper.toChannelStateResponses(List.of())).thenReturn(List.of());

            // Act
            List<ChatVoiceChannelStateResponse> result = service.listParticipants(user, organizationId);

            // Assert
            assertThat(result).isEmpty();
            verifyNoInteractions(chatVoiceParticipantRepository);
            verify(chatVoiceParticipantMapper).toChannelStateResponses(List.of());
        }
    }
}
