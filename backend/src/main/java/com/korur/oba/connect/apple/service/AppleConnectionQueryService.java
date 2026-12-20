package com.korur.oba.connect.apple.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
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
}
