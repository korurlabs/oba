package com.korur.oba.shrine.device.dto.projection;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * A Mac to ask for its installed apps, because it just accepted one the server waits for.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public interface DeviceAppListTargetProjection {

    UUID getOrganizationId();

    UUID getDeviceId();
}
