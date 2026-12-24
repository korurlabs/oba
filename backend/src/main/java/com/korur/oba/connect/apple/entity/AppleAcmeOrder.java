package com.korur.oba.connect.apple.entity;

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
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * A certificate order of an ACME account on an Apple connection, a row of connect.apple_acme_orders.
 *
 * Bigger picture:
 * The order names one Mac through the ClientIdentifier Ulak handed out at enroll, resolved to its
 * enrollment request and serial when the order is created. It has exactly one authorization with one
 * device-attest-01 challenge, which share the order's id. The attestation writes the attested UDID and
 * the hash of the attested key, which the certificate request must carry; issuance writes the
 * certificate chain and the PENDING enrollment. The ClientIdentifier is stored only encrypted and the
 * class has no toString, so neither a database read nor a log line can replay it. The id and timestamps
 * come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository
 */
@Entity
@Table(name = "apple_acme_orders", schema = "connect")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AppleAcmeOrder extends BaseEntity {

    // -------------Atts-----------//

    /** Organization of the connection, set once from the connection and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Apple connection the order was placed on; its device CA signs the certificate. */
    @Column(name = "connection_id", nullable = false, updatable = false)
    private UUID connectionId;

    /** Account that placed the order; only that account may read or finalize it. */
    @Column(name = "account_id", nullable = false, updatable = false)
    private UUID accountId;

    /** Enrollment request the order's ClientIdentifier resolved to, of the same organization. */
    @Column(name = "enrollment_request_id", nullable = false, updatable = false)
    private UUID enrollmentRequestId;

    /** Where the order stands; a new order starts PENDING. */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private AppleAcmeOrderStatus status = AppleAcmeOrderStatus.PENDING;

    /** The ClientIdentifier the Mac ordered for, as AESEncryptionService output; echoed in the order. */
    @Column(name = "client_identifier_encrypted", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String clientIdentifierEncrypted;

    /** Serial number of the enrollment request; the attested serial must equal it. */
    @Column(name = "serial_number", length = 64, nullable = false, updatable = false)
    private String serialNumber;

    /** Random token of the device-attest-01 challenge; the attestation's freshness value is its SHA-256. */
    @Column(name = "challenge_token", length = 64, nullable = false, updatable = false)
    private String challengeToken;

    /** When the order stops being accepted. */
    @Column(name = "expires_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant expiresAt;

    /** UDID the attestation proved; null until the challenge passes. Copied into the certificate. */
    @Column(name = "attested_udid", length = 64, nullable = true)
    private String attestedUdid;

    /** SHA-256 of the attested public key, lowercase hex; the certificate request must carry this key. */
    @Column(name = "attested_key_sha256", length = 64, nullable = true)
    private String attestedKeySha256;

    /** Issued certificate and the device CA certificate, PEM; null until the order is VALID. */
    @Column(name = "certificate_chain", columnDefinition = "TEXT", nullable = true)
    private String certificateChain;

    /** PENDING enrollment written at issuance; null until the order is VALID. */
    @Column(name = "enrollment_id", nullable = true)
    private UUID enrollmentId;
}
