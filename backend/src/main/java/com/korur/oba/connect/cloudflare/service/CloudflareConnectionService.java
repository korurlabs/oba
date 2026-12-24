package com.korur.oba.connect.cloudflare.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionCreateRequest;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionUpdateRequest;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Writes to an organization's Cloudflare connection: the admin's create, update and delete, each written in
 * one transaction with its audit row.
 *
 * Bigger picture:
 * The connection names the Cloudflare Access application whose signed posture requests Ulak answers for
 * the organization, so every change of it is audited.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @see com.korur.oba.connect.cloudflare.service.impl.CloudflareConnectionServiceImpl
 */
public interface CloudflareConnectionService {

    /**
     * Purpose:
     * Creates the organization's one connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param actor          the admin creating it, stored as the creator and the audit actor
     * @param organizationId organization of the request
     * @param request        the Access application's team domain and AUD tag
     * @return the new connection
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException when the organization already
     *         has a connection or another connection holds the AUD tag
     */
    CloudflareConnectionResponse createConnection(User actor, UUID organizationId,
                                                  CloudflareConnectionCreateRequest request);

    /**
     * Purpose:
     * Replaces the team domain and the AUD tag of the organization's connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param actor          the admin changing it, the audit actor
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @param request        the new values and the version they are based on
     * @return the changed connection
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when the organization has no
     *         such connection
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException when the version is outdated or
     *         another connection holds the AUD tag
     */
    CloudflareConnectionResponse updateConnection(User actor, UUID organizationId, UUID connectionId,
                                                  CloudflareConnectionUpdateRequest request);

    /**
     * Purpose:
     * Deletes the organization's connection, after which no posture request resolves to the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param actor          the admin deleting it, the audit actor
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when the organization has no
     *         such connection
     */
    void deleteConnection(User actor, UUID organizationId, UUID connectionId);
}
