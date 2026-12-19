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
    public static final String NOT_CONFIGURED = "LiveKit {} not called: the integration is not configured";
    public static final String NOT_FOUND = "LiveKit {} found no room {}";
    public static final String STATUS_REFUSED = "LiveKit {} answered status {} for room {}";
    public static final String UNREACHABLE = "LiveKit {} could not be reached for room {}";
}
