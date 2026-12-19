package com.korur.oba.apps.kazan.chat.dto.signal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.dto.projection.ChatVoiceParticipantRefProjection;
import com.korur.oba.connect.realtime.dto.RealtimeSignal;

/**
 * The full list of who is in one voice channel, sent to its readers after every change. It holds ids only:
 * the client shows names from the organization members it already holds.
 *
 * @param type         VOICE_STATE
 * @param channelId    the voice channel
 * @param participants the connected users, in join order
 */
public record ChatVoiceStateSignal(String type, UUID channelId, List<Participant> participants)
        implements RealtimeSignal {

    /**
     * One connected user.
     *
     * @param userId   the user
     * @param joinedAt when LiveKit saw the user join (UTC)
     */
    public record Participant(UUID userId, Instant joinedAt) {
    }

    /**
     * Builds the state signal of one channel.
     *
     * @param channelId    the voice channel
     * @param participants the connected users, in join order
     * @return the signal
     */
    public static ChatVoiceStateSignal of(UUID channelId, List<ChatVoiceParticipantRefProjection> participants) {
        List<Participant> entries = new ArrayList<>();
        for (ChatVoiceParticipantRefProjection participant : participants) {
            entries.add(new Participant(participant.getUserId(), participant.getJoinedAt()));
        }
        return new ChatVoiceStateSignal(ChatConstant.SIGNAL_VOICE_STATE, channelId, List.copyOf(entries));
    }
}
