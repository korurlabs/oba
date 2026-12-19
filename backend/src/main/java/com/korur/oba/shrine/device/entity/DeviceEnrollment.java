package com.korur.oba.shrine.device.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;

/**
 * Purpose:
 * One management identity of a Mac, a row of shrine.device_enrollments: the certificate the Mac signs
 * every message with, and what Ulak needs to reach the Mac under it.
 *
 * Bigger picture:
 * Written PENDING at certificate issuance. A wiped Mac enrolls again and a certificate is renewed as a
 * new row, so one {@link Device} keeps a history of enrollments that is never deleted on its own. The
 * push token, push magic and bootstrap token are secrets of the Mac: the class has no toString, so
 * printing the entity never logs them. The id and timestamps come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository
 */
@Entity
@Table(name = "device_enrollments", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceEnrollment extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that manages the Mac, set once at issuance and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Device this identity belongs to, a device of the same organization; never moves to another device.
     */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /**
     * Where the identity stands; a new enrollment starts PENDING.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private DeviceEnrollmentStatus status = DeviceEnrollmentStatus.PENDING;

    /**
     * SHA-256 fingerprint of the identity certificate, in lowercase hex; unique across all organizations,
     * because it selects the enrollment of a signed message before the organization is known.
     */
    @Column(name = "identity_certificate_sha256", length = 64, nullable = false, updatable = false)
    private String identityCertificateSha256;

    /**
     * End of the validity of the identity certificate; renewal starts ahead of it.
     */
    @Column(name = "identity_certificate_not_after", columnDefinition = "TIMESTAMP WITH TIME ZONE",
            nullable = false, updatable = false)
    private Instant identityCertificateNotAfter;

    /**
     * Serial number the Mac attested at issuance; Authenticate must report the same.
     */
    @Column(name = "attested_serial_number", length = 64, nullable = false, updatable = false)
    private String attestedSerialNumber;

    /**
     * UDID the Mac attested at issuance; Authenticate must report the same.
     */
    @Column(name = "attested_udid", length = 64, nullable = false, updatable = false)
    private String attestedUdid;

    /**
     * APNs topic the Mac listens on; null until its first TokenUpdate.
     */
    @Column(name = "push_topic", length = 255, nullable = true)
    private String pushTopic;

    /**
     * APNs device token that wakes the Mac; a secret of the Mac, null until its first TokenUpdate.
     */
    @Column(name = "push_token", length = 255, nullable = true)
    private String pushToken;

    /**
     * Value the Mac expects in every push it accepts; a secret of the Mac, null until its first
     * TokenUpdate.
     */
    @Column(name = "push_magic", length = 64, nullable = true)
    private String pushMagic;

    /**
     * Bootstrap token the Mac escrows, already encrypted by the caller; null until the Mac sends one.
     */
    @Column(name = "bootstrap_token_encrypted", columnDefinition = "TEXT", nullable = true)
    private String bootstrapTokenEncrypted;

    /**
     * Whether the Mac waits in Setup Assistant for its configuration before it lets the user continue.
     */
    @Builder.Default
    @Column(name = "awaiting_configuration", nullable = false)
    private boolean awaitingConfiguration = false;

    /**
     * Enrollment of the same device this one renews; null for a first enrollment or an enrollment
     * after a wipe.
     */
    @Column(name = "renews_enrollment_id", nullable = true, updatable = false)
    private UUID renewsEnrollmentId;

    /**
     * When the enrollment became ACTIVE; null before.
     */
    @Column(name = "enrolled_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant enrolledAt;

    /**
     * When the enrollment became INACTIVE; set exactly when the status is INACTIVE.
     */
    @Column(name = "deactivated_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant deactivatedAt;

    /**
     * Why the enrollment became INACTIVE; set exactly when the status is INACTIVE.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "deactivation_reason", nullable = true)
    private DeviceDeactivationReason deactivationReason;
}
