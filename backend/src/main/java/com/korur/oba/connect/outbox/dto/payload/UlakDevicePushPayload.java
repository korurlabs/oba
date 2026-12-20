package com.korur.oba.connect.outbox.dto.payload;

// 3. Java SDK
import java.util.UUID;

/**
 * Payload of an MDM push to one enrollment of a Mac, sent through the outbox.
 *
 * <p>Only ids: the outbox logs its payload when a delivery fails, and the push token and push magic
 * are secrets of the Mac, so the handler reads them from the enrollment when it sends.</p>
 *
 * @param organizationId the organization that manages the Mac
 * @param enrollmentId   the enrollment whose push token wakes the Mac
 */
public record UlakDevicePushPayload(UUID organizationId, UUID enrollmentId) {
}
