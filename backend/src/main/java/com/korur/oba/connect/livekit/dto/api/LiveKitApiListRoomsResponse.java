package com.korur.oba.connect.livekit.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// 3. Java SDK
import java.util.List;

/**
 * The answer of ListRooms. LiveKit leaves the list out when no room is open, so it may be null.
 *
 * @param rooms the open rooms
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LiveKitApiListRoomsResponse(List<Room> rooms) {

    /**
     * An open room. Only its name is kept; LiveKit sends many more fields.
     *
     * @param name the room's name
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Room(String name) {
    }
}
