package com.korur.oba.connect.livekit.dto;

// 3. Java SDK
import java.time.Instant;

/**
 * A signed LiveKit access token.
 *
 * @param token     the compact token
 * @param expiresAt when the token stops being accepted, UTC
 */
public record LiveKitToken(String token, Instant expiresAt) {
}
