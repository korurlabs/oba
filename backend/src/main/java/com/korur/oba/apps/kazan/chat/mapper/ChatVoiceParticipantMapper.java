package com.korur.oba.apps.kazan.chat.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceChannelStateResponse;
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceParticipantResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatVoiceParticipant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Maps the participants of voice channels to the responses a client shows in its sidebar.
 *
 * The names of every participant are read in one lookup, however many channels and participants there are.
 */
@Component
@RequiredArgsConstructor
public class ChatVoiceParticipantMapper {

    private final UserQueryService userQueryService;

    /**
     * Groups participants by their channel, keeping the order they come in.
     *
     * @param participants the participants of one or more voice channels, in join order
     * @return one state per channel that has participants
     */
    public List<ChatVoiceChannelStateResponse> toChannelStateResponses(List<ChatVoiceParticipant> participants) {
        // Everyone connected, looked up at once by their user id
        Map<UUID, User> usersById = findUsers(participants);

        // Each channel lists its own participants, in the order they joined
        Map<UUID, List<ChatVoiceParticipantResponse>> participantsByChannel =
                buildParticipantsByChannel(participants, usersById);

        return buildChannelStates(participantsByChannel);
    }

    private Map<UUID, User> findUsers(List<ChatVoiceParticipant> participants) {
        Set<UUID> userIds = new LinkedHashSet<>();
        for (ChatVoiceParticipant participant : participants) {
            userIds.add(participant.getUserId());
        }
        Map<UUID, User> usersById = new HashMap<>();
        for (User user : userQueryService.getUserEntitiesByIds(new ArrayList<>(userIds))) {
            usersById.put(user.getId(), user);
        }
        return usersById;
    }

    private Map<UUID, List<ChatVoiceParticipantResponse>> buildParticipantsByChannel(
            List<ChatVoiceParticipant> participants, Map<UUID, User> usersById) {
        Map<UUID, List<ChatVoiceParticipantResponse>> participantsByChannel = new LinkedHashMap<>();
        for (ChatVoiceParticipant participant : participants) {
            String firstName = null;
            String lastName = null;
            // A user who is gone or has no profile shows without a name
            User user = usersById.get(participant.getUserId());
            if (user != null && user.getProfile() != null) {
                firstName = user.getProfile().getFirstName();
                lastName = user.getProfile().getLastName();
            }
            List<ChatVoiceParticipantResponse> channelParticipants =
                    participantsByChannel.get(participant.getChannelId());
            if (channelParticipants == null) {
                channelParticipants = new ArrayList<>();
                participantsByChannel.put(participant.getChannelId(), channelParticipants);
            }
            channelParticipants.add(ChatVoiceParticipantResponse.builder()
                    .userId(participant.getUserId())
                    .firstName(firstName)
                    .lastName(lastName)
                    .joinedAt(participant.getJoinedAt())
                    .build());
        }
        return participantsByChannel;
    }

    private List<ChatVoiceChannelStateResponse> buildChannelStates(
            Map<UUID, List<ChatVoiceParticipantResponse>> participantsByChannel) {
        List<ChatVoiceChannelStateResponse> states = new ArrayList<>();
        for (Map.Entry<UUID, List<ChatVoiceParticipantResponse>> entry : participantsByChannel.entrySet()) {
            states.add(ChatVoiceChannelStateResponse.builder()
                    .channelId(entry.getKey())
                    .participants(List.copyOf(entry.getValue()))
                    .build());
        }
        return states;
    }
}
