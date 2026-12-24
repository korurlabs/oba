package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;

/**
 * Purpose:
 * The enrollment an identity certificate was issued for, as the device authentication needs it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param id             the enrollment ID
 * @param organizationId the organization of the enrollment
 * @param deviceId       the device of the enrollment
 * @param status         the status when it was read; the check-in re-reads it under the device-row lock
 */
public record DeviceSignerEnrollment(UUID id, UUID organizationId, UUID deviceId, DeviceEnrollmentStatus status) {
}
