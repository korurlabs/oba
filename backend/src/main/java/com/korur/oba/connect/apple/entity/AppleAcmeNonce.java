package com.korur.oba.connect.apple.entity;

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
 * A Replay-Nonce an Apple connection's ACME server handed out, a row of connect.apple_acme_nonces.
 *
 * Bigger picture:
 * Every signed ACME request carries one nonce, which is accepted once and only on the connection it was
 * issued under, so a captured request cannot be sent again. Accepting a nonce deletes its row; an unused
 * one expires. The id and timestamps come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.connect.apple.repository.AppleAcmeNonceRepository
 */
@Entity
@Table(name = "apple_acme_nonces", schema = "connect")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AppleAcmeNonce extends BaseEntity {

    // -------------Atts-----------//

    /** Organization of the connection, set once from the connection. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Apple connection the nonce was issued under; it is refused on any other. */
    @Column(name = "connection_id", nullable = false, updatable = false)
    private UUID connectionId;

    /** The nonce as sent in the Replay-Nonce header, base64url; unique across all connections. */
    @Column(name = "nonce", length = 64, nullable = false, updatable = false)
    private String nonce;

    /** When the nonce stops being accepted. */
    @Column(name = "expires_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant expiresAt;
}
