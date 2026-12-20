package com.korur.oba.connect.apple.service;

// 1. Framework-level
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Writes to an organization's Apple connection: the admin's create, delete, push certificate request and
 * push certificate upload, each in one transaction with its audit row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.connect.apple.service.impl.AppleConnectionServiceImpl
 */
public interface AppleConnectionService {

    /**
     * Purpose:
     * Creates the organization's one connection, PENDING, with its generated device CA, profile signing,
     * FileVault escrow and Apple Business key pairs.
     *
     * @param actor          the admin creating it, stored as the creator and the audit actor
     * @param organizationId organization of the request
     * @return the new connection
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_APPLE_CONNECTION_EXISTS
     *         when the organization already has a connection
     */
    AppleConnectionResponse createConnection(User actor, UUID organizationId);

    /**
     * Purpose:
     * Deletes the organization's connection with every key it holds.
     *
     * @param actor          the admin deleting it, the audit actor
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_CONNECTION_FOUND
     *         when the organization has no such connection
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_APPLE_CONNECTION_IN_USE
     *         while an enrollment of the organization is PENDING, AUTHENTICATED or ACTIVE
     */
    void deleteConnection(User actor, UUID organizationId, UUID connectionId);

    /**
     * Purpose:
     * Creates a push certificate request for the connection: a new push key held apart as pending and its
     * CSR signed with Korur's MDM vendor key, for the admin to upload at identity.apple.com.
     *
     * Bigger picture:
     * The pending key replaces an earlier pending one, never the active push key, so pushes keep working
     * until the certificate of this request is uploaded.
     *
     * @param actor          the admin requesting it, the audit actor
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @return the base64 request file
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_CONNECTION_FOUND
     *         when the organization has no such connection
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException
     *         STA_APPLE_MDM_VENDOR_NOT_CONFIGURED when the vendor pair is not configured
     */
    String createApnsRequest(User actor, UUID organizationId, UUID connectionId);

    /**
     * Purpose:
     * Stores the push certificate Apple issued for the pending request and makes its key the active push
     * key.
     *
     * Bigger picture:
     * The certificate must belong to the pending key and name an MDM push topic, the same topic as the
     * stored one once a topic is set; otherwise nothing changes. The connection becomes CONNECTED when it
     * also holds an unexpired Apple Business token.
     *
     * @param actor          the admin uploading it, the audit actor
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @param file           the push certificate PEM as uploaded
     * @return the connection after the upload
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_CONNECTION_FOUND
     *         when the organization has no such connection
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException
     *         STA_APPLE_APNS_REQUEST_MISSING when no request waits for its certificate
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException when the file is no
     *         readable certificate, belongs to another key, names no push topic or another topic
     */
    AppleConnectionResponse uploadApnsCertificate(User actor, UUID organizationId, UUID connectionId,
                                                  MultipartFile file);
}
