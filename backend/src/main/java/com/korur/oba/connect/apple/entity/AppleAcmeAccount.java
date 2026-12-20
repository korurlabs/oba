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
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * An account key a Mac registered on an Apple connection's ACME server, a row of
 * connect.apple_acme_accounts.
 *
 * Bigger picture:
 * The Mac signs every later ACME request with this key and names the account by its URL (kid), so the
 * public key is kept to verify those signatures. An account belongs to the connection it was created
 * under and to that connection's organization: an account of another connection is never accepted. The
 * id and timestamps come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.connect.apple.repository.AppleAcmeAccountRepository
 */
@Entity
@Table(name = "apple_acme_accounts", schema = "connect")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AppleAcmeAccount extends BaseEntity {

    // -------------Atts-----------//

    /** Organization of the connection, set once from the connection and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Apple connection the account was registered under. */
    @Column(name = "connection_id", nullable = false, updatable = false)
    private UUID connectionId;

    /** RFC 7638 thumbprint of the account key, base64url; finds the account when the Mac registers again. */
    @Column(name = "jwk_thumbprint", length = 64, nullable = false, updatable = false)
    private String jwkThumbprint;

    /** Public account key as a JSON Web Key; it verifies every later request of the account. */
    @Column(name = "public_jwk", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String publicJwk;
}
