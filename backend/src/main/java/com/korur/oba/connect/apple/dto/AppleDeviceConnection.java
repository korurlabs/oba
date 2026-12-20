package com.korur.oba.connect.apple.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The Apple connection a device path names, as the device chains need it: which organization it serves
 * and whether a new Mac may enroll through it. It carries no key, certificate or token.
 *
 * @param id             the connection id from the path
 * @param organizationId the organization of the connection, the only source of a Mac's organization
 * @param enrollmentOpen true when the connection holds an unexpired Apple Business token and push
 *                       certificate, which a new enrollment needs and an enrolled Mac does not
 */
public record AppleDeviceConnection(UUID id, UUID organizationId, boolean enrollmentOpen) {
}
