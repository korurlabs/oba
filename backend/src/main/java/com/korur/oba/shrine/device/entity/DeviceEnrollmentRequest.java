package com.korur.oba.shrine.device.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * A ClientIdentifier handed to a Mac that asks to enroll, a row of shrine.device_enrollment_requests,
 * bound to one serial number and valid until it expires or is used.
 *
 * Bigger picture:
 * Only the SHA-256 hash of the value is kept, so a read of the database cannot replay a live value. A
 * renewal request names the ACTIVE {@link DeviceEnrollment} it renews. The id and timestamps come from
 * {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository
 */
@Entity
@Table(name = "device_enrollment_requests", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceEnrollmentRequest extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization the Mac enrolls into, set once when the request is made and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * SHA-256 hash of the ClientIdentifier, in lowercase hex; the value itself is never stored.
     */
    @Column(name = "client_identifier_sha256", length = 64, nullable = false, updatable = false)
    private String clientIdentifierSha256;

    /**
     * Serial number of the Mac the request was made for; the issued certificate must carry the same.
     */
    @Column(name = "serial_number", length = 64, nullable = false, updatable = false)
    private String serialNumber;

    /**
     * Enrollment of the same organization this request renews; null for a first enrollment.
     */
    @Column(name = "renews_enrollment_id", nullable = true, updatable = false)
    private UUID renewsEnrollmentId;

    /**
     * When the request stops being accepted.
     */
    @Column(name = "expires_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant expiresAt;

    /**
     * When a certificate was issued for the request; null while it is unused.
     */
    @Column(name = "used_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant usedAt;
}
