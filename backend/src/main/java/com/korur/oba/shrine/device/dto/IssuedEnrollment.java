package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

/**
 * A Mac identity certificate the ACME server just issued, to be bound to a PENDING enrollment.
 *
 * @param organizationId      the organization of the issuing connection, the only source of it
 * @param enrollmentRequestId the enrollment request the order's ClientIdentifier resolved to
 * @param serialNumber        the attested serial, equal to the request's
 * @param udid                the attested UDID
 * @param certificateSha256   SHA-256 of the certificate DER, lowercase hex
 * @param notAfter            when the certificate expires
 */
public record IssuedEnrollment(UUID organizationId, UUID enrollmentRequestId, String serialNumber, String udid,
                               String certificateSha256, Instant notAfter) {
}
