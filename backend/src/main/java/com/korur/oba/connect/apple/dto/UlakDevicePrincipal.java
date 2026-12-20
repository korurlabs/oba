package com.korur.oba.connect.apple.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * The caller of a device path: a Mac, proven by a signature of its identity key.
 *
 * Bigger picture:
 * The organization is the path connection's, and the signer's enrollment belongs to the same
 * organization, so a message never chooses the organization it acts on. The enrollment's state is not
 * part of the principal: the check-in re-reads it under the device-row lock.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param organizationId the organization of the connection and the enrollment
 * @param connectionId   the Apple connection in the path
 * @param deviceId       the device the enrollment belongs to
 * @param enrollmentId   the enrollment whose certificate signed the message
 */
public record UlakDevicePrincipal(UUID organizationId, UUID connectionId, UUID deviceId, UUID enrollmentId) {
}
