package com.korur.oba.connect.livekit.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 2. Third-party
import com.nimbusds.jwt.SignedJWT;
import org.hamcrest.Matchers;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.livekit.dto.LiveKitParticipant;
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

class LiveKitRoomClientUnitTest {

    private static final String INTERNAL_URL = "http://livekit-service:7880";
    private static final String SERVICE_URL = INTERNAL_URL + "/twirp/livekit.RoomService/";
    private static final String ROOM = "kazan-voice-3b4c5d6e-7f80-4a91-b2c3-d4e5f6a7b8c9";

    private final LiveKitProperties properties = new LiveKitProperties();
    private final List<String> sentAuthorizations = new ArrayList<>();
    private MockRestServiceServer liveKitServer;
    private LiveKitRoomClient client;

    @BeforeEach
    void setUp() {
        properties.setPublicUrl("wss://livekit.example.test");
        properties.setInternalUrl(INTERNAL_URL);
        properties.setApiKey("kazan-test");
        properties.setApiSecret("a-livekit-api-secret-of-at-least-32-bytes");
        LoggingService loggingService = mock(LoggingService.class);
        LiveKitTokenHelper tokenHelper = new LiveKitTokenHelper(properties,
                Clock.fixed(Instant.parse("2026-12-19T10:00:00Z"), ZoneOffset.UTC), loggingService);
        RestClient.Builder builder = RestClient.builder();
        liveKitServer = MockRestServiceServer.bindTo(builder).build();
        client = new LiveKitRoomClient(builder.build(), properties, tokenHelper, loggingService);
    }

    @Nested
    @DisplayName("Listing the participants of a room")
    class ListParticipants {

        @Test
        @DisplayName("The participants come from RoomService, asked with a bearer token for the room")
        void roomWithParticipants_listsThem() {
            // Arrange: LiveKit lists two participants, with fields Oba does not read.
            liveKitServer.expect(requestTo(SERVICE_URL + "ListParticipants"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", Matchers.startsWith("Bearer ey")))
                    .andExpect(content().json("{\"room\":\"" + ROOM + "\"}"))
                    .andRespond(withSuccess("{\"participants\":[{\"sid\":\"PA_1\",\"identity\":\"user-1\","
                            + "\"state\":\"ACTIVE\"},{\"sid\":\"PA_2\",\"identity\":\"user-2\"}]}",
                            MediaType.APPLICATION_JSON));

            // Act: list the room.
            List<LiveKitParticipant> participants = client.listParticipants(ROOM);

            // Assert: both participants, by session id and identity.
            assertThat(participants).containsExactly(new LiveKitParticipant("PA_1", "user-1"),
                    new LiveKitParticipant("PA_2", "user-2"));
            liveKitServer.verify();
        }

        @Test
        @DisplayName("An empty room, whose answer leaves the list out, has no participants")
        void emptyRoom_listsNobody() {
            // Arrange: LiveKit answers an empty object.
            liveKitServer.expect(requestTo(SERVICE_URL + "ListParticipants"))
                    .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

            // Act: list the room.
            List<LiveKitParticipant> participants = client.listParticipants(ROOM);

            // Assert: nobody.
            assertThat(participants).isEmpty();
        }

        @Test
        @DisplayName("A room LiveKit does not know has no participants")
        void unknownRoom_listsNobody() {
            // Arrange: LiveKit answers not found.
            liveKitServer.expect(requestTo(SERVICE_URL + "ListParticipants"))
                    .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"code\":\"not_found\",\"msg\":\"room not found\"}"));

            // Act: list the room.
            List<LiveKitParticipant> participants = client.listParticipants(ROOM);

            // Assert: nobody, and no failure.
            assertThat(participants).isEmpty();
        }

        @Test
        @DisplayName("A failing LiveKit is reported as unavailable, never as an empty room")
        void failingServer_isReportedAsUnavailable() {
            // Arrange: LiveKit fails.
            liveKitServer.expect(requestTo(SERVICE_URL + "ListParticipants"))
                    .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

            // Act and Assert: the caller gets a 502 it cannot mistake for an empty room.
            assertThatThrownBy(() -> client.listParticipants(ROOM))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "LVK_UPS_001");
        }

        @Test
        @DisplayName("Without the integration RoomService is not called")
        void notConfigured_callsNothing() {
            // Arrange: no internal address.
            properties.setInternalUrl("");

            // Act and Assert: refused before any request.
            assertThatThrownBy(() -> client.listParticipants(ROOM))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "LVK_INT_001");
            liveKitServer.verify();
        }

        @Test
        @DisplayName("The listing token may manage the room but not close it")
        void listParticipantsToken_cannotCloseTheRoom() throws Exception {
            // Arrange: LiveKit answers, and the token sent is kept.
            liveKitServer.expect(requestTo(SERVICE_URL + "ListParticipants"))
                    .andExpect(request -> sentAuthorizations.add(request.getHeaders().getFirst("Authorization")))
                    .andRespond(withSuccess("{\"participants\":[]}", MediaType.APPLICATION_JSON));

            // Act: list the room.
            client.listParticipants(ROOM);

            // Assert: the token manages this one room and cannot close it.
            assertThat(findSentGrants()).containsEntry("room", ROOM)
                    .containsEntry("roomAdmin", true)
                    .doesNotContainKey("roomCreate");
            liveKitServer.verify();
        }
    }

    @Nested
    @DisplayName("Disconnecting a participant from a room")
    class RemoveParticipant {

        @Test
        @DisplayName("RemoveParticipant is called for the room and the identity, with a bearer token for the room")
        void participant_isRemoved() {
            // Arrange: LiveKit removes the participant.
            liveKitServer.expect(requestTo(SERVICE_URL + "RemoveParticipant"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", Matchers.startsWith("Bearer ey")))
                    .andExpect(content().json("{\"room\":\"" + ROOM + "\",\"identity\":\"user-1\"}"))
                    .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

            // Act: remove the participant.
            client.removeParticipant(ROOM, "user-1");

            // Assert: LiveKit was asked.
            liveKitServer.verify();
        }

        @Test
        @DisplayName("A participant who already left is no failure")
        void participantGone_isNoFailure() {
            // Arrange: LiveKit does not know the participant.
            liveKitServer.expect(requestTo(SERVICE_URL + "RemoveParticipant"))
                    .andRespond(withStatus(HttpStatus.NOT_FOUND));

            // Act: remove the participant.
            client.removeParticipant(ROOM, "user-1");

            // Assert: the call was made and nothing was thrown.
            liveKitServer.verify();
        }

        @Test
        @DisplayName("A failing media server is reported as unavailable")
        void failingServer_isReportedAsUnavailable() {
            // Arrange: LiveKit fails.
            liveKitServer.expect(requestTo(SERVICE_URL + "RemoveParticipant"))
                    .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

            // Act and Assert: a 502 reaches the caller.
            assertThatThrownBy(() -> client.removeParticipant(ROOM, "user-1"))
                    .isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("The disconnecting token may manage the room but not close it")
        void removeParticipantToken_cannotCloseTheRoom() throws Exception {
            // Arrange: LiveKit answers, and the token sent is kept.
            liveKitServer.expect(requestTo(SERVICE_URL + "RemoveParticipant"))
                    .andExpect(request -> sentAuthorizations.add(request.getHeaders().getFirst("Authorization")))
                    .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

            // Act: remove the participant.
            client.removeParticipant(ROOM, "user-1");

            // Assert: the token manages this one room and cannot close it.
            assertThat(findSentGrants()).containsEntry("room", ROOM)
                    .containsEntry("roomAdmin", true)
                    .doesNotContainKey("roomCreate");
            liveKitServer.verify();
        }
    }

    @Nested
    @DisplayName("Closing a room")
    class DeleteRoom {

        @Test
        @DisplayName("DeleteRoom is called for the room, with a bearer token for the room")
        void room_isDeleted() {
            // Arrange: LiveKit closes the room.
            liveKitServer.expect(requestTo(SERVICE_URL + "DeleteRoom"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", Matchers.startsWith("Bearer ey")))
                    .andExpect(content().json("{\"room\":\"" + ROOM + "\"}"))
                    .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

            // Act: close the room.
            client.deleteRoom(ROOM);

            // Assert: LiveKit was asked.
            liveKitServer.verify();
        }

        @Test
        @DisplayName("A room that is gone already is no failure")
        void roomGone_isNoFailure() {
            // Arrange: LiveKit does not know the room.
            liveKitServer.expect(requestTo(SERVICE_URL + "DeleteRoom"))
                    .andRespond(withStatus(HttpStatus.NOT_FOUND));

            // Act: close the room.
            client.deleteRoom(ROOM);

            // Assert: the call was made and nothing was thrown.
            liveKitServer.verify();
        }

        @Test
        @DisplayName("A failing media server is reported as unavailable")
        void failingServer_isReportedAsUnavailable() {
            // Arrange: LiveKit fails.
            liveKitServer.expect(requestTo(SERVICE_URL + "DeleteRoom"))
                    .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

            // Act and Assert: a 502 reaches the caller.
            assertThatThrownBy(() -> client.deleteRoom(ROOM)).isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("The closing token may manage and close the room")
        void deleteRoomToken_mayCloseTheRoom() throws Exception {
            // Arrange: LiveKit answers, and the token sent is kept.
            liveKitServer.expect(requestTo(SERVICE_URL + "DeleteRoom"))
                    .andExpect(request -> sentAuthorizations.add(request.getHeaders().getFirst("Authorization")))
                    .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

            // Act: close the room.
            client.deleteRoom(ROOM);

            // Assert: the token manages and may close this one room.
            assertThat(findSentGrants()).containsEntry("room", ROOM)
                    .containsEntry("roomAdmin", true)
                    .containsEntry("roomCreate", true);
            liveKitServer.verify();
        }
    }

    private Map<String, Object> findSentGrants() throws Exception {
        // The one call made carried its token as "Bearer <token>".
        String token = sentAuthorizations.get(0).substring("Bearer ".length());
        return SignedJWT.parse(token).getJWTClaimsSet().getJSONObjectClaim("video");
    }

    @Nested
    @DisplayName("Listing the open rooms")
    class ListRooms {

        @Test
        @DisplayName("ListRooms is called with an empty filter, and the rooms' names are returned")
        void openRooms_areListedByName() {
            // Arrange: LiveKit has two rooms open.
            liveKitServer.expect(requestTo(SERVICE_URL + "ListRooms"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", Matchers.startsWith("Bearer ey")))
                    .andExpect(content().json("{}"))
                    .andRespond(withSuccess("{\"rooms\":[{\"sid\":\"RM_1\",\"name\":\"" + ROOM
                            + "\"},{\"sid\":\"RM_2\",\"name\":\"other\"}]}", MediaType.APPLICATION_JSON));

            // Act
            List<String> rooms = client.listRooms();

            // Assert
            assertThat(rooms).containsExactly(ROOM, "other");
            liveKitServer.verify();
        }

        @Test
        @DisplayName("No open room is an empty list")
        void noRooms_listsNone() {
            // Arrange: LiveKit leaves the list out.
            liveKitServer.expect(requestTo(SERVICE_URL + "ListRooms"))
                    .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

            // Act and Assert
            assertThat(client.listRooms()).isEmpty();
        }

        @Test
        @DisplayName("A failing media server is reported as unavailable")
        void failingServer_isReportedAsUnavailable() {
            // Arrange
            liveKitServer.expect(requestTo(SERVICE_URL + "ListRooms"))
                    .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

            // Act and Assert
            assertThatThrownBy(() -> client.listRooms()).isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("The listing token may only list rooms, and manage, join or close none")
        void listRoomsToken_onlyLists() throws Exception {
            // Arrange: LiveKit answers, and the token sent is kept.
            liveKitServer.expect(requestTo(SERVICE_URL + "ListRooms"))
                    .andExpect(request -> sentAuthorizations.add(request.getHeaders().getFirst("Authorization")))
                    .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

            // Act: list the open rooms.
            client.listRooms();

            // Assert: the token carries the listing grant and nothing else.
            assertThat(findSentGrants()).containsOnlyKeys("roomList")
                    .containsEntry("roomList", true);
            liveKitServer.verify();
        }
    }
}
