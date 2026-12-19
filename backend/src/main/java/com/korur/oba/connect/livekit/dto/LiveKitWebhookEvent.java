package com.korur.oba.connect.livekit.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A webhook event LiveKit posts about a room. Only the fields Oba reads are kept; LiveKit sends many more.
 * Room and participant are absent on events that are not about them.
 *
 * @param id          the event's id, for the log
 * @param event       the event's name, such as participant_joined
 * @param room        the room it is about
 * @param participant the participant it is about
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LiveKitWebhookEvent(String id, String event, Room room, Participant participant) {

    /**
     * The room of a webhook event.
     *
     * @param name the room's name
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Room(String name) {
    }

    /**
     * The participant of a webhook event.
     *
     * @param sid      the participant's session id, new on every join
     * @param identity the identity its token named
     * @param joinedAt when it joined, in seconds since the epoch; LiveKit sends it as a string
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Participant(String sid, String identity, Long joinedAt) {
    }
}
