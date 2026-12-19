package com.korur.oba.connect.livekit.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A participant LiveKit lists in a room. Only the fields Oba reads are kept; LiveKit sends many more.
 *
 * @param sid      the participant's session id, new on every join
 * @param identity the identity its token named
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LiveKitParticipant(String sid, String identity) {
}
