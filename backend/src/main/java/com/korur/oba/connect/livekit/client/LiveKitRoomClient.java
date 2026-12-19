package com.korur.oba.connect.livekit.client;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.livekit.constant.LiveKitConstant;
import com.korur.oba.connect.livekit.dto.LiveKitParticipant;
import com.korur.oba.connect.livekit.dto.api.LiveKitApiListParticipantsResponse;
import com.korur.oba.connect.livekit.dto.api.LiveKitApiListRoomsResponse;
import com.korur.oba.connect.livekit.dto.api.LiveKitApiRoomParticipantRequest;
import com.korur.oba.connect.livekit.dto.api.LiveKitApiRoomRequest;
import com.korur.oba.connect.livekit.exception.ExceptionDomainLiveKitError;
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.livekit.constant.client.LiveKitRoomClientLogConstant.*;

/**
 * Calls LiveKit's RoomService inside the cluster: lists the open rooms, lists a room's participants,
 * disconnects one, and closes a room.
 * It knows nothing of channels or organizations.
 *
 * Each call carries its own short-lived token limited to the one room, or to listing the rooms when it
 * concerns none; only the close call's token may close a room.
 * Without the integration no token can be signed, so nothing is called. A room LiveKit does not know is no
 * failure: nobody is in it. Any other failure is a 502 with the error logged.
 * Calls are not retried here: the callers repeat on their own schedule, and a caller that changes state on a
 * listing must not act on a guess.
 */
public class LiveKitRoomClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(LiveKitRoomClient.class);

    private final RestClient restClient;
    private final LiveKitProperties properties;
    private final LiveKitTokenHelper tokenHelper;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param restClient     a client with the media server's timeouts that follows no redirect
     * @param properties     the media server's configuration
     * @param tokenHelper    the helper that signs each call's token
     * @param loggingService the logging service
     */
    public LiveKitRoomClient(RestClient restClient, LiveKitProperties properties, LiveKitTokenHelper tokenHelper,
                             LoggingService loggingService) {
        this.restClient = restClient;
        this.properties = properties;
        this.tokenHelper = tokenHelper;
        this.loggingService = loggingService;
    }

    /**
     * Lists who is connected to a room.
     *
     * @param room the room's name
     * @return the participants; empty when the room does not exist
     */
    public List<LiveKitParticipant> listParticipants(String room) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, LISTING_PARTICIPANTS, room);
        // Sign the call with the right to manage this room.
        String token = tokenHelper.signRoomServiceToken(room);
        // Ask LiveKit; a room it does not know answers nothing.
        LiveKitApiListParticipantsResponse response = callRoomService(LiveKitConstant.METHOD_LIST_PARTICIPANTS,
                room, token, new LiveKitApiRoomRequest(room), LiveKitApiListParticipantsResponse.class);
        // A missing room and an empty one both have no participants.
        List<LiveKitParticipant> participants = selectParticipants(response);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, PARTICIPANTS_LISTED, participants.size(), room);
        return participants;
    }

    /**
     * Disconnects a participant from a room. One who already left, or a room that is gone, is no failure.
     *
     * @param room     the room's name
     * @param identity the identity the participant's token named
     */
    public void removeParticipant(String room, String identity) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, REMOVING_PARTICIPANT, identity, room);
        // Sign the call with the right to manage this room.
        String token = tokenHelper.signRoomServiceToken(room);
        // Ask LiveKit to disconnect them; a participant it does not know is gone already.
        callRoomService(LiveKitConstant.METHOD_REMOVE_PARTICIPANT, room, token,
                new LiveKitApiRoomParticipantRequest(room, identity), Void.class);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, PARTICIPANT_REMOVED, identity, room);
    }

    /**
     * Closes a room, which disconnects everyone in it. A room that is gone already is no failure.
     *
     * @param room the room's name
     */
    public void deleteRoom(String room) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, DELETING_ROOM, room);
        // Sign the call with the right to close this room, which no other call carries.
        String token = tokenHelper.signRoomCloseToken(room);
        // Ask LiveKit to close it; a room it does not know is closed already.
        callRoomService(LiveKitConstant.METHOD_DELETE_ROOM, room, token, new LiveKitApiRoomRequest(room),
                Void.class);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ROOM_DELETED, room);
    }

    /**
     * Lists the names of the open rooms.
     *
     * @return the room names; empty when no room is open
     */
    public List<String> listRooms() {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, LISTING_ROOMS);
        // Sign the call with the right to list rooms only: it concerns no single room.
        String token = tokenHelper.signRoomListToken();
        // Ask LiveKit for every open room; the empty body filters none out.
        LiveKitApiListRoomsResponse response = callRoomService(LiveKitConstant.METHOD_LIST_ROOMS, null, token,
                Map.of(), LiveKitApiListRoomsResponse.class);
        // Only the names say which channel a room belongs to.
        List<String> roomNames = selectRoomNames(response);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ROOMS_LISTED, roomNames.size());
        return roomNames;
    }

    private <T> T callRoomService(String method, String room, String token, Object request,
                                  Class<T> responseType) {
        try {
            return restClient.post()
                    .uri(properties.getInternalUrl().trim() + LiveKitConstant.ROOM_SERVICE_PATH + method)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(responseType);
        } catch (RestClientResponseException exception) {
            // LiveKit answers 404 for a room or participant it does not know: nobody to list or remove.
            if (exception.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, NOT_FOUND, method, room);
                return null;
            }
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, STATUS_REFUSED, exception, method,
                    exception.getStatusCode().value(), room);
            throw new BadGatewayException(ExceptionDomainLiveKitError.UPS_LIVEKIT_UNAVAILABLE);
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UNREACHABLE, exception, method, room);
            throw new BadGatewayException(ExceptionDomainLiveKitError.UPS_LIVEKIT_UNAVAILABLE);
        }
    }

    private List<LiveKitParticipant> selectParticipants(LiveKitApiListParticipantsResponse response) {
        List<LiveKitParticipant> participants = new ArrayList<>();
        if (response == null || response.participants() == null) {
            return participants;
        }
        participants.addAll(response.participants());
        return participants;
    }

    private List<String> selectRoomNames(LiveKitApiListRoomsResponse response) {
        List<String> roomNames = new ArrayList<>();
        if (response == null || response.rooms() == null) {
            return roomNames;
        }
        for (LiveKitApiListRoomsResponse.Room room : response.rooms()) {
            roomNames.add(room.name());
        }
        return roomNames;
    }
}
