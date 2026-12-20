package com.korur.oba.connect.apple.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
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
 * @updated 2026-12-20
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
}
