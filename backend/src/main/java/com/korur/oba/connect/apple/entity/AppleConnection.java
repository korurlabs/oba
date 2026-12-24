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
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * One organization's Apple credentials for Ulak, a row of connect.apple_connections.
 *
 * Bigger picture:
 * An organization has at most one connection. It holds the four key pairs Ulak generates when the
 * connection is created (device CA, profile signer, FileVault escrow and Apple Business token key) and
 * the values the admin brings from Apple afterwards (the Apple Business server token, the push
 * certificate, its key and its topic). Every private key and the server token are stored only as
 * {@link com.korur.oba.dojo.security.service.AESEncryptionService#encrypt} output and decrypted in
 * memory where they are used; certificates and their expiry dates are plain, because they are public and
 * the daily expiry check queries them. The entity has no toString of its own, so a log line or an
 * exception can never print a credential.
 *
 * The organization's connection is removed with the organization. The id and the created and updated
 * times come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.connect.apple.repository.AppleConnectionRepository
 */
@Entity
@Table(name = "apple_connections", schema = "connect")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AppleConnection extends BaseEntity {

    // -------------Atts-----------//

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private AppleConnectionStatus status = AppleConnectionStatus.PENDING;

    /**
     * Error code of the latest failed check; null after a success. Never Apple's raw message.
     */
    @Column(name = "last_error", length = 1000, nullable = true)
    private String lastError;

    /**
     * Last time a check succeeded; null before the first success.
     */
    @Column(name = "last_verified_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant lastVerifiedAt;

    // -------------Device CA-----------//

    /**
     * Certificate PEM of the CA that issues the Macs' identity certificates; it issues nothing else.
     */
    @Column(name = "device_ca_certificate", columnDefinition = "TEXT", nullable = false)
    private String deviceCaCertificate;

    /**
     * Encrypted PKCS#8 PEM of the device CA key. Never replaced: a new CA would invalidate every Mac's
     * identity.
     */
    @Column(name = "device_ca_key_encrypted", columnDefinition = "TEXT", nullable = false)
    private String deviceCaKeyEncrypted;

    @Column(name = "device_ca_not_after", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant deviceCaNotAfter;

    // -------------Profile signer-----------//

    /**
     * Certificate PEM of the key that signs the profiles sent to the Macs; it signs nothing else.
     */
    @Column(name = "profile_signing_certificate", columnDefinition = "TEXT", nullable = false)
    private String profileSigningCertificate;

    @Column(name = "profile_signing_key_encrypted", columnDefinition = "TEXT", nullable = false)
    private String profileSigningKeyEncrypted;

    @Column(name = "profile_signing_not_after", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant profileSigningNotAfter;

    // -------------FileVault escrow-----------//

    /**
     * Certificate PEM the Macs encrypt their FileVault recovery keys to.
     */
    @Column(name = "filevault_escrow_certificate", columnDefinition = "TEXT", nullable = false)
    private String filevaultEscrowCertificate;

    /**
     * Encrypted PKCS#8 PEM of the escrow key. Never replaced: a new key would make every escrowed recovery
     * key unreadable.
     */
    @Column(name = "filevault_escrow_key_encrypted", columnDefinition = "TEXT", nullable = false)
    private String filevaultEscrowKeyEncrypted;

    @Column(name = "filevault_escrow_not_after", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant filevaultEscrowNotAfter;

    // -------------Apple Business-----------//

    /**
     * Public certificate PEM the admin uploads to Apple Business, which encrypts the server token to it.
     */
    @Column(name = "abm_certificate", columnDefinition = "TEXT", nullable = false)
    private String abmCertificate;

    /**
     * Encrypted PKCS#8 PEM of the key that decrypts the server token. Kept across token renewals, so
     * Apple Business needs no new certificate.
     */
    @Column(name = "abm_key_encrypted", columnDefinition = "TEXT", nullable = false)
    private String abmKeyEncrypted;

    @Column(name = "abm_not_after", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant abmNotAfter;

    /**
     * Encrypted Apple Business server token; null until the admin uploads one.
     */
    @Column(name = "abm_server_token_encrypted", columnDefinition = "TEXT", nullable = true)
    private String abmServerTokenEncrypted;

    @Column(name = "abm_token_not_after", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant abmTokenNotAfter;

    /**
     * Apple's cursor of the MDM server's device list; null before the first read and after Apple
     * stopped accepting it. A position, not a credential, so it is stored plain.
     */
    @Column(name = "abm_device_cursor", columnDefinition = "TEXT", nullable = true)
    private String abmDeviceCursor;

    /**
     * False while the first full read of the device list is in progress, so the cursor continues that
     * read; true once it is complete, so the cursor reads the changes since.
     */
    @Builder.Default
    @Column(name = "abm_devices_fetched", nullable = false)
    private boolean abmDevicesFetched = false;

    /**
     * The enrollment profile Ulak defined at Apple for this connection; null until the first Mac needs it.
     */
    @Column(name = "abm_profile_uuid", length = 64, nullable = true)
    private String abmProfileUuid;

    /**
     * When the current or last full read of the device list started from the beginning; null before the
     * first. A Mac not listed since then is marked removed once that read completes.
     */
    @Column(name = "abm_full_read_started_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant abmFullReadStartedAt;

    // -------------Push (APNs)-----------//

    /**
     * Push certificate PEM Apple issued for this connection; null until the admin uploads one.
     */
    @Column(name = "apns_certificate", columnDefinition = "TEXT", nullable = true)
    private String apnsCertificate;

    @Column(name = "apns_key_encrypted", columnDefinition = "TEXT", nullable = true)
    private String apnsKeyEncrypted;

    @Column(name = "apns_certificate_not_after", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant apnsCertificateNotAfter;

    /**
     * Push topic, read from the push certificate's subject at upload and never typed; every enrolled Mac
     * is bound to it.
     */
    @Column(name = "apns_topic", length = 255, nullable = true)
    private String apnsTopic;

    /**
     * Encrypted key of a push request whose certificate is not uploaded yet, kept apart so a renewal in
     * progress never replaces the working push key.
     */
    @Column(name = "apns_pending_key_encrypted", columnDefinition = "TEXT", nullable = true)
    private String apnsPendingKeyEncrypted;

    // -------------Ownership-----------//

    /**
     * Organization that owns the connection, set once on create from the request's checked organization
     * and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * User who created the connection; cleared when that user is deleted, the connection stays.
     */
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;
}
