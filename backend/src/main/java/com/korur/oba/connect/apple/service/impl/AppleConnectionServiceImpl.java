package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.client.AbmClient;
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.abm.helper.AbmServerTokenDecryptor;
import com.korur.oba.connect.apple.constant.ApnsConstant;
import com.korur.oba.connect.apple.constant.AppleConnectionConstant;
import com.korur.oba.connect.apple.constant.service.AppleConnectionServiceLogConstant;
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.ApnsCsrSigner;
import com.korur.oba.connect.apple.helper.AppleConnectionCheckHelper;
import com.korur.oba.connect.apple.helper.AppleConnectionKeyGenerator;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.mapper.AppleConnectionMapper;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.connect.apple.service.AppleConnectionService;
import com.korur.oba.connect.apple.validator.AppleConnectionValidator;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

/**
 * Purpose:
 * Writes an organization's Apple connection; see {@link AppleConnectionService}.
 *
 * Bigger picture:
 * The admin's writes run behind the ADMIN role the access interceptor checks and load the connection by
 * id and organization, so another organization's connection reads as missing. Each write records its
 * audit row in its own transaction through {@link AuditService#logInCurrentTransaction}, so a refused or
 * rolled-back write leaves no row and a committed one always has its row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class AppleConnectionServiceImpl implements AppleConnectionService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleConnectionServiceImpl.class);

    private final AppleConnectionRepository appleConnectionRepository;
    private final AppleConnectionMapper appleConnectionMapper;
    private final AppleConnectionValidator appleConnectionValidator;
    private final AppleConnectionKeyGenerator appleConnectionKeyGenerator;
    private final ApnsCsrSigner apnsCsrSigner;
    private final AppleCredentialHelper appleCredentialHelper;
    private final AbmServerTokenDecryptor abmServerTokenDecryptor;
    private final AbmClient abmClient;
    private final AESEncryptionService aesEncryptionService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final OrganizationQueryService organizationQueryService;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public AppleConnectionResponse createConnection(User actor, UUID organizationId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.CONNECTION_CREATING);
        // An organization has one connection; a second create is refused before any key is generated.
        appleConnectionValidator.ensureNoConnectionYet(organizationId);
        // The organization's name goes into every certificate's subject, so an admin can tell whose it is.
        Organization organization = organizationQueryService.getOrganizationEntityById(organizationId);
        // A new connection starts PENDING, owned by the organization of the request and created by the admin.
        AppleConnection connection = AppleConnection.builder()
                .organizationId(organizationId)
                .createdById(actor.getId())
                .build();
        // Generate the four key pairs; the private keys reach the row only encrypted.
        appleConnectionKeyGenerator.generateKeys(connection, organization.getName());
        // Write at once, so a concurrent create that won the race answers the same conflict.
        connection = saveNewConnection(connection);
        // One audit row with the new expiries, committed with the connection.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                AppleConnectionConstant.AUDIT_ACTION_CONNECTION_CREATED, AppleConnectionConstant.AUDIT_ENTITY_TYPE,
                connection.getId(), null, appleConnectionMapper.toAuditValues(connection)));
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.CONNECTION_CREATED,
                connection.getId());
        return appleConnectionMapper.toResponse(connection);
    }

    @Override
    @Transactional
    public void deleteConnection(User actor, UUID organizationId, UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.CONNECTION_DELETING,
                connectionId);
        // A connection of another organization answers like a missing one. The row lock makes a Mac's
        // issuance in progress finish first, so its PENDING enrollment is seen below.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId,
                connectionId);
        // A Mac still enrolled would lose its identity's CA and its escrowed recovery key.
        appleConnectionValidator.ensureNoEnrolledMac(connection);
        // What the connection held, for the audit row, read before the row is gone.
        Map<String, Object> deletedValues = appleConnectionMapper.toAuditValues(connection);
        // Delete the connection with every key it holds.
        appleConnectionRepository.delete(connection);
        // One audit row with what was deleted, committed with the delete.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                AppleConnectionConstant.AUDIT_ACTION_CONNECTION_DELETED, AppleConnectionConstant.AUDIT_ENTITY_TYPE,
                connectionId, deletedValues, null));
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.CONNECTION_DELETED,
                connectionId);
    }

    @Override
    @Transactional
    public String createApnsRequest(User actor, UUID organizationId, UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.APNS_REQUEST_CREATING,
                connectionId);
        // A connection of another organization answers like a missing one; the row stays locked, so no other
        // step of this connection writes in between.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId,
                connectionId);
        // Without Korur's vendor identity Apple would refuse the request, so none is made.
        appleConnectionValidator.ensureMdmVendorConfigured();
        // The organization's name goes into the CSR, so the admin can tell whose request it is at Apple.
        Organization organization = organizationQueryService.getOrganizationEntityById(organizationId);
        // What the connection held before, for the audit row.
        Map<String, Object> oldValues = appleConnectionMapper.toAuditValues(connection);
        // A new push key and its vendor-signed CSR.
        ApnsCsrSigner.SignedApnsRequest signedRequest = apnsCsrSigner.createSignedRequest(organization.getName());
        // Hold the key apart, encrypted, replacing an earlier pending key but never the active one.
        connection.setApnsPendingKeyEncrypted(aesEncryptionService.encrypt(signedRequest.privateKeyPem()));
        connection = appleConnectionRepository.save(connection);
        // One audit row for the request, committed with the pending key.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                AppleConnectionConstant.AUDIT_ACTION_APNS_REQUEST_CREATED, AppleConnectionConstant.AUDIT_ENTITY_TYPE,
                connectionId, oldValues, appleConnectionMapper.toAuditValues(connection)));
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.APNS_REQUEST_CREATED,
                connectionId);
        return signedRequest.request();
    }

    @Override
    @Transactional
    public AppleConnectionResponse uploadApnsCertificate(User actor, UUID organizationId, UUID connectionId,
                                                         MultipartFile file) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionServiceLogConstant.APNS_CERTIFICATE_UPLOADING, connectionId);
        // The file is present and small, before any of it is read.
        appleConnectionValidator.ensureCertificateUploadable(file);
        // A connection of another organization answers like a missing one; the row stays locked, so no other
        // step of this connection writes in between.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId,
                connectionId);
        // A certificate is accepted only for the key of a waiting request.
        appleConnectionValidator.ensureApnsRequestPending(connection);
        // Read the uploaded certificate; an unreadable file is the admin's to fix.
        X509Certificate certificate = appleCredentialHelper.readCertificate(AppleCredentialSource.UPLOAD,
                ApnsConstant.CERTIFICATE_LABEL, readUploadedText(file, connectionId));
        // The certificate must be the one Apple issued for the pending key.
        PrivateKey pendingKey = appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED,
                ApnsConstant.PENDING_PRIVATE_KEY_LABEL,
                aesEncryptionService.decrypt(connection.getApnsPendingKeyEncrypted()));
        appleCredentialHelper.ensureKeyMatchesCertificate(AppleCredentialSource.UPLOAD,
                ApnsConstant.PENDING_PRIVATE_KEY_LABEL, pendingKey, ApnsConstant.CERTIFICATE_LABEL, certificate);
        // The topic comes from the certificate, is an MDM push topic and never changes once set.
        String topic = appleCredentialHelper.findSubjectUid(certificate);
        appleConnectionValidator.ensureApnsTopic(topic);
        appleConnectionValidator.ensureApnsTopicUnchanged(connection, topic);
        // What the connection held before, for the audit row.
        Map<String, Object> oldValues = appleConnectionMapper.toAuditValues(connection);
        // Only now the pending pair becomes the active one; the certificate is stored alone, without
        // anything else the file held.
        connection.setApnsCertificate(appleCredentialHelper.writeCertificatePem(AppleCredentialSource.UPLOAD,
                ApnsConstant.CERTIFICATE_LABEL, certificate));
        connection.setApnsKeyEncrypted(connection.getApnsPendingKeyEncrypted());
        connection.setApnsCertificateNotAfter(certificate.getNotAfter().toInstant());
        connection.setApnsTopic(topic);
        connection.setApnsPendingKeyEncrypted(null);
        // With an unexpired Apple Business token as well, the connection is ready for Macs.
        markConnectedWhenComplete(connection);
        connection = appleConnectionRepository.save(connection);
        // One audit row with the old and new expiry and topic, committed with the certificate.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                AppleConnectionConstant.AUDIT_ACTION_APNS_CERTIFICATE_UPLOADED,
                AppleConnectionConstant.AUDIT_ENTITY_TYPE, connectionId, oldValues,
                appleConnectionMapper.toAuditValues(connection)));
        // Record the business event without the certificate.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.APNS_CERTIFICATE_UPLOADED,
                connectionId, connection.getApnsCertificateNotAfter(), connection.getStatus());
        return appleConnectionMapper.toResponse(connection);
    }

    /**
     * Not one transaction: the token is decrypted and proven at Apple first, with the connection read
     * unlocked, and only then a short transaction locks the row, reads it again and stores the token.
     * Holding the row lock and a database connection while Apple answers would stall every other step of
     * the connection for up to the client's timeouts. Reading the row again under the lock keeps what a
     * concurrent step stored meanwhile; the ABM key the token was decrypted with is never replaced, so a
     * row that still exists still holds it.
     */
    @Override
    public AppleConnectionResponse uploadAbmToken(User actor, UUID organizationId, UUID connectionId,
                                                  MultipartFile file) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.ABM_TOKEN_UPLOADING,
                connectionId);
        // The file is present and small, before any of it is read.
        appleConnectionValidator.ensureServerTokenUploadable(file);
        // A connection of another organization answers like a missing one; read without a lock, see above.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExists(organizationId, connectionId);
        // The connection's ABM pair, which Apple Business encrypted the token to.
        PrivateKey abmKey = appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED,
                AbmConstant.TOKEN_PRIVATE_KEY_LABEL, aesEncryptionService.decrypt(connection.getAbmKeyEncrypted()));
        X509Certificate abmCertificate = appleCredentialHelper.readCertificate(AppleCredentialSource.STORED,
                AbmConstant.TOKEN_CERTIFICATE_LABEL, connection.getAbmCertificate());
        // Decrypt the token; a file made for another MDM server or lacking a field is the admin's to fix.
        AbmServerToken serverToken = abmServerTokenDecryptor.decrypt(readUploadedBytes(file, connectionId),
                abmCertificate, abmKey);
        // Apple must accept the token: a session and one account call prove it, and a refusal ends the upload.
        AbmSession session = abmClient.openSession(serverToken);
        abmClient.fetchAccount(session);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.ABM_TOKEN_PROVEN,
                connectionId);
        // The token as Apple gave it, encrypted with the application key; the .p7m itself is not kept.
        String serverTokenEncrypted = aesEncryptionService.encrypt(objectMapper.writeValueAsString(serverToken));
        // Store it in a short transaction of its own, the row locked and read again.
        AppleConnection stored = transactionTemplate.execute((TransactionStatus status) -> {
            // A connection deleted meanwhile answers like a missing one; the row stays locked until the commit.
            AppleConnection locked = appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId,
                    connectionId);
            // What the connection held before, for the audit row.
            Map<String, Object> oldValues = appleConnectionMapper.toAuditValues(locked);
            // The new token replaces the old one, with its expiry for the expiry warnings.
            locked.setAbmServerTokenEncrypted(serverTokenEncrypted);
            locked.setAbmTokenNotAfter(serverToken.accessTokenExpiry());
            // With an unexpired push certificate as well, the connection is ready for Macs.
            markConnectedWhenComplete(locked);
            AppleConnection saved = appleConnectionRepository.save(locked);
            // One audit row with the old and new token expiry, committed with the token.
            auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                    AppleConnectionConstant.AUDIT_ACTION_ABM_TOKEN_UPLOADED, AppleConnectionConstant.AUDIT_ENTITY_TYPE,
                    connectionId, oldValues, appleConnectionMapper.toAuditValues(saved)));
            return saved;
        });
        // Record the business event without the token.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.ABM_TOKEN_UPLOADED,
                connectionId, stored.getAbmTokenNotAfter(), stored.getStatus());
        return appleConnectionMapper.toResponse(stored);
    }

    @Override
    @Transactional
    public Optional<AppleConnection> recordCheckResult(UUID organizationId, UUID connectionId,
                                                      String checkedServerTokenEncrypted, String accountCallError) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.CHECK_RESULT_RECORDING,
                connectionId);
        // The time the credentials' ends are judged at, and the verified time of a success.
        Instant now = Instant.now(clock);
        // The row locked and read again, so the result lands on what an upload stored meanwhile.
        Optional<AppleConnection> found = appleConnectionRepository.findByIdAndOrganizationIdForUpdate(connectionId,
                organizationId);
        // An ended credential first, then a refused account call of the token still stored.
        String checkError = findCheckError(found, checkedServerTokenEncrypted, accountCallError, now);
        // The state the check leads to: FAILING on its error, CONNECTED when clean and complete.
        AppleConnectionStatus checkedStatus = selectCheckedStatus(found, checkError, now);
        // Store the state the check found.
        return storeCheckResult(connectionId, found, checkError, checkedStatus, now);
    }

    /**
     * Reads the uploaded server token as it came. A part the server cannot read back is a server fault, not
     * the admin's, so it is logged at ERROR and answered with 500; the file's content is never logged.
     */
    private byte[] readUploadedBytes(MultipartFile file, UUID connectionId) {
        try {
            return file.getBytes();
        } catch (IOException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionServiceLogConstant.ABM_TOKEN_FILE_UNREADABLE, exception, connectionId);
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
    }

    /**
     * Reads the uploaded file as text. A part the server cannot read back is a server fault, not the
     * admin's, so it is logged at ERROR and answered with 500; the file's content is never logged.
     */
    private String readUploadedText(MultipartFile file, UUID connectionId) {
        try {
            return new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionServiceLogConstant.APNS_CERTIFICATE_FILE_UNREADABLE, exception, connectionId);
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
    }

    /**
     * Sets the connection CONNECTED, clearing the last error, once it holds both an Apple Business token
     * and a push certificate that are unexpired; otherwise the status stays as it is, so a connection
     * without its token stays PENDING and one whose token expired stays FAILING.
     */
    private void markConnectedWhenComplete(AppleConnection connection) {
        if (AppleConnectionCheckHelper.isComplete(connection, Instant.now(clock))) {
            connection.setStatus(AppleConnectionStatus.CONNECTED);
            connection.setLastError(null);
        }
    }

    @Override
    @Transactional
    public void recordAbmDevicePosition(UUID organizationId, UUID connectionId, String deviceCursor,
                                        boolean devicesFetched) {
        // Record what was asked, without the cursor.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionServiceLogConstant.ABM_DEVICE_POSITION_RECORDING, connectionId, devicesFetched);
        // Locked and read again, so the save puts back nothing another step stored meanwhile.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId,
                connectionId);
        // Where the next read continues.
        connection.setAbmDeviceCursor(deviceCursor);
        connection.setAbmDevicesFetched(devicesFetched);
        appleConnectionRepository.save(connection);
    }

    @Override
    @Transactional
    public void recordAbmFullReadStarted(UUID organizationId, UUID connectionId, Instant startedAt) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionServiceLogConstant.ABM_FULL_READ_STARTING, connectionId, startedAt);
        // Locked and read again, so the save puts back nothing another step stored meanwhile.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId,
                connectionId);
        // The read starts from the beginning; a Mac not listed since the start is removed once it completes.
        connection.setAbmDeviceCursor(null);
        connection.setAbmDevicesFetched(false);
        connection.setAbmFullReadStartedAt(startedAt);
        appleConnectionRepository.save(connection);
    }

    @Override
    @Transactional
    public void recordAbmProfile(UUID organizationId, UUID connectionId, String profileUuid) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.ABM_PROFILE_RECORDING,
                connectionId, profileUuid);
        // Locked and read again, so the save puts back nothing another step stored meanwhile.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId,
                connectionId);
        // Later batches are assigned this profile instead of defining a new one.
        connection.setAbmProfileUuid(profileUuid);
        appleConnectionRepository.save(connection);
    }

    @Override
    @Transactional
    public void recordAbmSyncSucceeded(UUID organizationId, UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionServiceLogConstant.ABM_SYNC_OUTCOME_RECORDING, connectionId, null);
        // Locked and read again, so the save puts back nothing another step stored meanwhile.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId,
                connectionId);
        // The sync's own earlier failure ends; a FAILING status keeps the daily check's error.
        clearSyncError(connection);
        appleConnectionRepository.save(connection);
    }

    @Override
    @Transactional
    public void recordAbmSyncFailed(UUID organizationId, UUID connectionId, String errorCode) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionServiceLogConstant.ABM_SYNC_OUTCOME_RECORDING, connectionId, errorCode);
        // Locked and read again, so the save puts back nothing another step stored meanwhile.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId,
                connectionId);
        // The code the admin sees on the connection; never Apple's text.
        connection.setLastError(errorCode);
        appleConnectionRepository.save(connection);
    }

    /**
     * Clears the last error unless the connection is FAILING: that status and its error are the daily
     * check's finding of an expired or refused credential, which a sync that happened to succeed does not
     * disprove.
     */
    private static void clearSyncError(AppleConnection connection) {
        if (connection.getStatus() != AppleConnectionStatus.FAILING) {
            connection.setLastError(null);
        }
    }

    /**
     * The error the check stores: the first ended credential, else the account call's refusal while the
     * refused token is still the stored one. A token replaced meanwhile was accepted by Apple at its upload,
     * so the refusal of the old one no longer describes the connection.
     */
    private static String findCheckError(Optional<AppleConnection> found, String checkedServerTokenEncrypted,
                                          String accountCallError, Instant now) {
        if (found.isEmpty()) {
            return null;
        }
        AppleExpiringCredential expired = AppleConnectionCheckHelper.findExpiredCredential(found.get(), now);
        if (expired != null) {
            return expired.getExpiredError().getCode();
        }
        if (accountCallError != null
                && Objects.equals(checkedServerTokenEncrypted, found.get().getAbmServerTokenEncrypted())) {
            return accountCallError;
        }
        return null;
    }

    /**
     * The status the check stores: FAILING on its error; CONNECTED after a clean check of a connection that
     * holds an unexpired token and push certificate; null when the check changes nothing, because the
     * connection is gone, incomplete, or holds an error another step stored, which the check does not test.
     */
    private static AppleConnectionStatus selectCheckedStatus(Optional<AppleConnection> found, String checkError,
                                                             Instant now) {
        if (found.isEmpty()) {
            return null;
        }
        if (checkError != null) {
            return AppleConnectionStatus.FAILING;
        }
        AppleConnection connection = found.get();
        if (connection.getLastError() != null && !AppleConnectionCheckHelper.isCheckError(connection.getLastError())) {
            return null;
        }
        if (AppleConnectionCheckHelper.isComplete(connection, now)) {
            return AppleConnectionStatus.CONNECTED;
        }
        return null;
    }

    /**
     * Stores the status the check selected: FAILING with its error, or CONNECTED, verified now, with the
     * error cleared. A connection deleted meanwhile is skipped.
     */
    private Optional<AppleConnection> storeCheckResult(UUID connectionId, Optional<AppleConnection> found,
                                                       String checkError, AppleConnectionStatus checkedStatus,
                                                       Instant now) {
        if (found.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionServiceLogConstant.CHECK_RESULT_SKIPPED_CONNECTION_GONE, connectionId);
            return found;
        }
        AppleConnection connection = found.get();
        if (checkedStatus == AppleConnectionStatus.FAILING) {
            connection.setStatus(AppleConnectionStatus.FAILING);
            connection.setLastError(checkError);
        } else if (checkedStatus == AppleConnectionStatus.CONNECTED) {
            connection.setStatus(AppleConnectionStatus.CONNECTED);
            connection.setLastError(null);
            connection.setLastVerifiedAt(now);
        }
        AppleConnection saved = appleConnectionRepository.save(connection);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionServiceLogConstant.CHECK_RESULT_RECORDED,
                connectionId, saved.getStatus(), saved.getLastError());
        return Optional.of(saved);
    }

    /**
     * Writes a new connection and flushes at once, so a concurrent create that inserted the organization's
     * connection after the validator's check is caught here and answered with the conflict that check
     * gives. Every other integrity failure goes up as it is.
     */
    private AppleConnection saveNewConnection(AppleConnection connection) {
        try {
            return appleConnectionRepository.saveAndFlush(connection);
        } catch (DataIntegrityViolationException exception) {
            // Only the one-connection constraint means a concurrent create won; anything else is a fault.
            String violatedConstraint = null;
            Throwable cause = exception;
            while (cause != null && violatedConstraint == null) {
                if (cause instanceof ConstraintViolationException violation) {
                    violatedConstraint = violation.getConstraintName();
                }
                cause = cause.getCause();
            }
            if (!AppleConnectionConstant.ORGANIZATION_UNIQUE_CONSTRAINT.equalsIgnoreCase(violatedConstraint)) {
                throw exception;
            }
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionServiceLogConstant.CONNECTION_CREATE_RACE_LOST);
            throw new ConflictException(ExceptionDomainAppleError.STA_APPLE_CONNECTION_EXISTS);
        }
    }
}
