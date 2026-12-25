package com.korur.oba.shrine.identity.event;

// 3. Java SDK
import java.util.UUID;

/**
 * Published in the transaction that gives a user another email address, which only their sign-in can bring.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param userId the user
 */
public record UserEmailChangedEvent(UUID userId) {
}
