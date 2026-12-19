package com.korur.oba.connect.livekit.constant;

// 3. Java SDK
import java.time.Duration;
import java.util.List;

/**
 * Settings of the LiveKit media server protocol: the property prefix, the token rules, the RoomService
 * methods Oba calls, the webhook events it reads and the timeouts of those calls.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class LiveKitConstant {

    private LiveKitConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROPERTIES_PREFIX = "oba.integrations.livekit";

    // HS256 needs a key of at least 256 bits; a shorter secret leaves the integration off.
    public static final int MIN_SECRET_BYTES = 32;

    public static final Duration ROOM_SERVICE_TOKEN_LIFETIME = Duration.ofMinutes(1);

    // Claim names of a LiveKit access token.
    public static final String CLAIM_NAME = "name";
    public static final String CLAIM_VIDEO = "video";
    public static final String GRANT_ROOM = "room";
    public static final String GRANT_ROOM_JOIN = "roomJoin";
    public static final String GRANT_ROOM_ADMIN = "roomAdmin";
    public static final String GRANT_ROOM_CREATE = "roomCreate";
    public static final String GRANT_ROOM_LIST = "roomList";
    public static final String GRANT_CAN_PUBLISH = "canPublish";
    public static final String GRANT_CAN_SUBSCRIBE = "canSubscribe";
    public static final String GRANT_CAN_PUBLISH_DATA = "canPublishData";
    public static final String GRANT_CAN_PUBLISH_SOURCES = "canPublishSources";

    // The tracks a person in a room may send: their voice, their camera and a shared screen with its sound.
    public static final List<String> TALK_SOURCES = List.of("microphone", "camera", "screen_share",
            "screen_share_audio");

    // RoomService is a Twirp service: every method is a JSON POST to this path plus the method name.
    public static final String ROOM_SERVICE_PATH = "/twirp/livekit.RoomService/";
    public static final String METHOD_LIST_PARTICIPANTS = "ListParticipants";
    public static final String METHOD_REMOVE_PARTICIPANT = "RemoveParticipant";
    public static final String METHOD_DELETE_ROOM = "DeleteRoom";
    public static final String METHOD_LIST_ROOMS = "ListRooms";

    // A webhook's token carries the base64 SHA-256 of the body it was signed for in this claim.
    public static final String CLAIM_SHA256 = "sha256";
    public static final String BODY_DIGEST_ALGORITHM = "SHA-256";

    // The webhook events that change who is connected to a room.
    public static final String EVENT_PARTICIPANT_JOINED = "participant_joined";
    public static final String EVENT_PARTICIPANT_LEFT = "participant_left";
    public static final String EVENT_PARTICIPANT_CONNECTION_ABORTED = "participant_connection_aborted";
    public static final String EVENT_ROOM_FINISHED = "room_finished";

    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
}
