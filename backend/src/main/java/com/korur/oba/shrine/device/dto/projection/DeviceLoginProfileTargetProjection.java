package com.korur.oba.shrine.device.dto.projection;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * A Mac that still needs its login profile, with what the profile is built from.
 *
 * Bigger picture:
 * The issuer and the team id are read from the organization's stored login settings, which were validated when
 * they were saved, so no request decides where a Mac registers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public interface DeviceLoginProfileTargetProjection {

    UUID getOrganizationId();

    UUID getDeviceId();

    String getSerialNumber();

    String getHardwareUuid();

    String getIssuer();

    String getTeamId();
}
