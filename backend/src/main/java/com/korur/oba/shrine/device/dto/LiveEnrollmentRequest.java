package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.util.UUID;

/**
 * An unused, unexpired enrollment request of an organization, as the ACME server needs it to accept an
 * order: the request it binds to and the serial the attestation must prove.
 *
 * @param id           the enrollment request
 * @param serialNumber the serial number recorded at enroll
 */
public record LiveEnrollmentRequest(UUID id, String serialNumber) {
}
