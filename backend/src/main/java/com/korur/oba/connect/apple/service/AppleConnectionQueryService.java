package com.korur.oba.connect.apple.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.abm.dto.AbmSyncState;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileRequest;
import com.korur.oba.connect.apple.dto.AppleMdmConnection;
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;

/**
 * Purpose:
 * Reads an organization's Apple connection for its admins. Every read is scoped to the organization, and
 * a connection of another organization answers exactly like a missing one. Writes live in
 * {@link AppleConnectionService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 * @see com.korur.oba.connect.apple.service.impl.AppleConnectionQueryServiceImpl
 */
public interface AppleConnectionQueryService {

    /**
     * Purpose:
     * Lists the organization's connections.
     *
     * @param organizationId organization of the request
     * @return the organization's connection, or an empty list when it has none; never more than one
     */
    List<AppleConnectionResponse> listConnections(UUID organizationId);

    /**
     * Purpose:
     * Returns one connection of the organization.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @return the connection
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_CONNECTION_FOUND
     *         when the organization has no such connection
     */
    AppleConnectionResponse getConnection(UUID organizationId, UUID connectionId);

    /**
     * Purpose:
     * Returns the public certificate PEM the admin uploads to Apple Business.
     *
     * Bigger picture:
     * Apple Business encrypts the server token to this certificate, so only the connection's own key can
     * read the token. The certificate is public; its key never leaves the backend.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @return the certificate PEM
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_CONNECTION_FOUND
     *         when the organization has no such connection
     */
    String getAbmCertificate(UUID organizationId, UUID connectionId);

    /**
     * Purpose:
     * Finds the connection a device path names, for the device security chains.
     *
     * Bigger picture:
     * A Mac reaches its organization only through the connection id in its URLs, before anyone is
     * authenticated, so the lookup is by id alone and its organization comes from the row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection id from the path
     * @return the connection, empty when no connection has that id
     */
    Optional<AppleDeviceConnection> findDeviceConnection(UUID connectionId);

    /**
     * Purpose:
     * Lists the IDs of every organization's connection, for the daily check.
     *
     * Bigger picture:
     * Not scoped to an organization: only the scheduler calls it, and it hands each ID to a check that
     * reads the row on its own.
     *
     * @return IDs of all connections, in ID order
     */
    List<UUID> listConnectionIds();

    /**
     * Purpose:
     * Opens a FileVault recovery key a Mac of the organization escrowed and returns the key itself.
     *
     * Bigger picture:
     * The escrow private key never leaves this domain; only the opened key does, for the audited OWNER
     * reveal that asks for it. Neither the CMS nor the key is logged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param recoveryKeyCms the base64 CMS the Mac escrowed, without the storage wrapping
     * @return the recovery key
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when the
     *         organization has no Apple connection
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException APL_INT_001 when
     *         the escrow pair or the envelope cannot be read
     */
    String openFileVaultRecoveryKey(UUID organizationId, String recoveryKeyCms);

    /**
     * Purpose:
     * Answers whether a FileVault recovery key a Mac reported opens with the organization's escrow pair.
     *
     * Bigger picture:
     * Only a key that opens can ever be revealed, so a Mac's report is checked before it replaces the key
     * Ulak holds; a Mac that escrowed to another server's certificate before it enrolled reports a key that
     * does not open. The opened key is dropped at once and nothing is logged but the answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Mac
     * @param recoveryKeyCms the base64 CMS the Mac reported
     * @return true when the envelope opens with the escrow pair and holds a well-formed recovery key
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when the
     *         organization has no Apple connection
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException APL_INT_001 when
     *         the stored escrow pair cannot be read
     */
    boolean canOpenFileVaultRecoveryKey(UUID organizationId, String recoveryKeyCms);

    /**
     * Purpose:
     * Returns the FileVault escrow certificate of the organization's Apple connection as DER.
     *
     * Bigger picture:
     * A Mac told to rotate its recovery key encrypts the new key to this certificate, so the new key
     * reaches Ulak only as CMS that the escrow pair opens, never in plaintext. The certificate is public;
     * its private key never leaves this domain.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @return the escrow certificate as DER
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when the
     *         organization has no Apple connection
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException APL_INT_001 when
     *         the stored certificate cannot be read
     */
    byte[] getFileVaultEscrowCertificate(UUID organizationId);

    /**
     * Purpose:
     * Signs a configuration profile with the profile signer of the organization's Apple connection.
     *
     * Bigger picture:
     * The signer key never leaves this domain; only the signed profile does, so the device domain can
     * store a profile ready to send to any Mac of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization whose connection signs
     * @param profile        the profile as XML property list bytes
     * @return the DER of the CMS SignedData holding the profile
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when the
     *         organization has no Apple connection
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException APL_INT_005 when
     *         signing fails, APL_INT_001 when the stored signer cannot be read
     */
    byte[] signProfile(UUID organizationId, byte[] profile);

    /**
     * Purpose:
     * Lists the connections of every organization whose Apple Business server token is stored and not
     * expired, for the device sync job.
     *
     * @return the connection ids
     */
    List<UUID> listAbmSyncConnectionIds();

    /**
     * Purpose:
     * Returns where the device sync of a connection stands, with its decrypted server token.
     *
     * Bigger picture:
     * Only the device sync job calls it; the token stays in memory for the run and is never returned by an
     * endpoint or logged.
     *
     * @param connectionId ID of the connection
     * @return the sync state
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_CONNECTION_FOUND
     *         when the connection was deleted meanwhile
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException
     *         INT_APPLE_STORED_CREDENTIAL_UNREADABLE when the stored token no longer reads
     */
    AbmSyncState getAbmSyncState(UUID connectionId);

    /**
     * Purpose:
     * Builds the Apple Business enrollment profile of a connection, assigned to the given Macs.
     *
     * Bigger picture:
     * Setup Assistant fetches the Mac's enrollment from the connection's enroll URL, supervises the Mac,
     * does not let the user skip or later remove management, and waits until Ulak sends DeviceConfigured.
     * A connection without the public device origin or a push topic gets no profile, because a Mac given
     * it could never be reached.
     *
     * @param connectionId  ID of the connection
     * @param serialNumbers the Macs to assign the profile to with its definition
     * @return the profile request
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_APPLE_ACME_NOT_CONFIGURED or
     *         STA_APPLE_APNS_TOPIC_MISSING
     */
    AbmProfileRequest buildAbmEnrollmentProfile(UUID connectionId, List<String> serialNumbers);

    /**
     * Purpose:
     * Resolves the connection a Mac names in its device path.
     *
     * Bigger picture:
     * A Mac has no user and no organization header: the connection in its path is the only source of the
     * organization, and its device CA the only anchor of the Mac's identity. The read is not scoped to an
     * organization, so the result is used only to authenticate the device request.
     *
     * @param connectionId the ID in the path
     * @return the connection with its device CA, empty when no connection has that ID
     */
    Optional<AppleMdmConnection> findMdmConnection(UUID connectionId);
}
