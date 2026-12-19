package com.korur.oba.connect.livekit.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.livekit.dto.LiveKitParticipant;

/**
 * The answer of ListParticipants. LiveKit leaves the list out when the room is empty, so it may be null.
 *
 * @param participants the participants in the room
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LiveKitApiListParticipantsResponse(List<LiveKitParticipant> participants) {
}
