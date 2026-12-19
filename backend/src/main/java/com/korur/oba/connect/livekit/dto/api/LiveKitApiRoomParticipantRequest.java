package com.korur.oba.connect.livekit.dto.api;

/** The body of a RoomService call about one participant of a room, named by room and identity. */
public record LiveKitApiRoomParticipantRequest(String room, String identity) {
}
