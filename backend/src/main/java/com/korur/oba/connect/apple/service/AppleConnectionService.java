package com.korur.oba.connect.apple.service;

// 1. Framework-level
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Writes to an organization's Apple connection: the admin's create, delete, push certificate request, push
 * certificate upload and Apple Business server token upload, each written in one transaction with its
 * audit row.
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

    /**
     * Purpose:
     * Stores the Apple Business server token an admin downloaded for the connection, once Apple accepted it.
     *
     * Bigger picture:
     * The .p7m must decrypt with the connection's own ABM key and hold every OAuth field, and Apple must
     * answer one account call with it; otherwise nothing changes and the stored token keeps working. The
     * token is stored decrypted and encrypted again with the application key, with its expiry for the
     * expiry warnings. The connection becomes CONNECTED when it also holds an unexpired push certificate.
     * Apple is called before the row is locked, so no lock waits on Apple.
     *
     * @param actor          the admin uploading it, the audit actor
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @param file           the .p7m file as uploaded
     * @return the connection after the upload
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_CONNECTION_FOUND
     *         when the organization has no such connection
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException
     *         API_APPLE_ABM_SERVER_TOKEN_UNREADABLE when the file does not decrypt with the connection's key
     *         or the token lacks a field
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException APL_UPS when Apple
     *         refuses the token or cannot be reached
     */
    AppleConnectionResponse uploadAbmToken(User actor, UUID organizationId, UUID connectionId, MultipartFile file);

    /**
     * Purpose:
     * Stores the result of the daily check of one connection.
     *
     * Bigger picture:
     * The check calls Apple before this runs, so no row lock waits on Apple; here the row is locked and
     * read again, and the result is judged on what it holds now. An ended credential sets FAILING with
     * that credential's error code. A refused account call sets FAILING with its error code, unless an
     * upload replaced the token meanwhile, which Apple accepted. Otherwise the connection becomes
     * CONNECTED, verified now, when it holds an unexpired token and push certificate; an error another
     * step stored stays until the upload that fixes it. A connection deleted meanwhile is skipped.
     *
     * @param organizationId              organization of the connection
     * @param connectionId                ID of the connection
     * @param checkedServerTokenEncrypted the stored token the account call used, null when none was made
     * @param accountCallError            error code of the refused account call, null when it succeeded or
     *                                    none was made
     * @return the connection as stored, so the caller judges its credentials on what it holds now; empty
     *         when it was deleted meanwhile
     */
    Optional<AppleConnection> recordCheckResult(UUID organizationId, UUID connectionId,
                                                String checkedServerTokenEncrypted, String accountCallError);
}
