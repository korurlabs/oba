package com.korur.oba.connect.livekit.constant.client;

/**
 * Log messages of the calls to LiveKit's RoomService.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class LiveKitRoomClientLogConstant {

    private LiveKitRoomClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String LISTING_PARTICIPANTS = "Listing the participants of LiveKit room {}";
    public static final String PARTICIPANTS_LISTED = "Listed {} participants of LiveKit room {}";
    public static final String REMOVING_PARTICIPANT = "Removing participant {} from LiveKit room {}";
    public static final String PARTICIPANT_REMOVED = "Removed participant {} from LiveKit room {}";
    public static final String DELETING_ROOM = "Deleting LiveKit room {}";
    public static final String ROOM_DELETED = "Deleted LiveKit room {}";
    public static final String LISTING_ROOMS = "Listing the open LiveKit rooms";
    public static final String ROOMS_LISTED = "Listed {} open LiveKit rooms";
    public static final String NOT_FOUND = "LiveKit {} found nothing to act on in room {}";
    public static final String STATUS_REFUSED = "LiveKit {} answered status {} for room {}";
    public static final String UNREACHABLE = "LiveKit {} could not be reached for room {}";
}
