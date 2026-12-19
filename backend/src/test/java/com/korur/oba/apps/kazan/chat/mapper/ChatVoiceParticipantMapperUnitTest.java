package com.korur.oba.apps.kazan.chat.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceChannelStateResponse;
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceParticipantResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatVoiceParticipant;
import com.korur.oba.apps.kazan.chat.mock_data.ChatMocks;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class ChatVoiceParticipantMapperUnitTest {

    private static final Instant FIRST_JOIN = Instant.parse("2026-12-19T10:00:00Z");
    private static final Instant SECOND_JOIN = Instant.parse("2026-12-19T10:01:00Z");

    @Mock
    private UserQueryService userQueryService;

    @InjectMocks
    private ChatVoiceParticipantMapper mapper;

    private ChatVoiceParticipant participant(UUID channelId, UUID userId, Instant joinedAt) {
        return ChatVoiceParticipant.builder()
                .channelId(channelId)
                .organizationId(UUID.randomUUID())
                .userId(userId)
                .participantSid("PA_" + userId)
                .joinedAt(joinedAt)
                .build();
    }

    @Nested
    @DisplayName("Mapping participants to the state of each channel")
    class ToChannelStateResponses {

        @Test
        @DisplayName("Participants are grouped by channel in the order they joined, with their names, looked up at once")
        void participants_areGroupedByChannelWithNames() {
            // Arrange: two users in one channel, the first again in a second channel.
            User ada = ChatMocks.user("Ada", "Lovelace");
            User alan = ChatMocks.user("Alan", "Turing");
            UUID talk = UUID.randomUUID();
            UUID standup = UUID.randomUUID();
            List<ChatVoiceParticipant> participants = List.of(
                    participant(talk, ada.getId(), FIRST_JOIN),
                    participant(standup, ada.getId(), FIRST_JOIN),
                    participant(talk, alan.getId(), SECOND_JOIN));
            when(userQueryService.getUserEntitiesByIds(List.of(ada.getId(), alan.getId())))
                    .thenReturn(List.of(ada, alan));

            // Act
            List<ChatVoiceChannelStateResponse> states = mapper.toChannelStateResponses(participants);

            // Assert: one state per channel, every field set, people read in one lookup.
            assertThat(states).containsExactly(
                    ChatVoiceChannelStateResponse.builder()
                            .channelId(talk)
                            .participants(List.of(
                                    new ChatVoiceParticipantResponse(ada.getId(), "Ada", "Lovelace", FIRST_JOIN),
                                    new ChatVoiceParticipantResponse(alan.getId(), "Alan", "Turing", SECOND_JOIN)))
                            .build(),
                    ChatVoiceChannelStateResponse.builder()
                            .channelId(standup)
                            .participants(List.of(
                                    new ChatVoiceParticipantResponse(ada.getId(), "Ada", "Lovelace", FIRST_JOIN)))
                            .build());
            verify(userQueryService).getUserEntitiesByIds(List.of(ada.getId(), alan.getId()));
        }

        @Test
        @DisplayName("A participant whose user is gone shows without a name")
        void unknownUser_hasNoName() {
            // Arrange: the user lookup finds nobody.
            UUID channelId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            when(userQueryService.getUserEntitiesByIds(List.of(userId))).thenReturn(List.of());

            // Act
            List<ChatVoiceChannelStateResponse> states =
                    mapper.toChannelStateResponses(List.of(participant(channelId, userId, FIRST_JOIN)));

            // Assert: the names are null, never a placeholder.
            assertThat(states.get(0).participants())
                    .containsExactly(new ChatVoiceParticipantResponse(userId, null, null, FIRST_JOIN));
        }
    }
}
