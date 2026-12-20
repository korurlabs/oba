package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.ApnsConstant;
import com.korur.oba.connect.apple.constant.AppleConnectionConstant;
import com.korur.oba.connect.apple.constant.service.AppleConnectionServiceLogConstant;
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.ApnsCsrSigner;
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
    private final AESEncryptionService aesEncryptionService;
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
        // A connection of another organization answers like a missing one.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExists(organizationId, connectionId);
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
        Instant now = Instant.now(clock);
        boolean abmTokenValid = connection.getAbmServerTokenEncrypted() != null
                && connection.getAbmTokenNotAfter() != null && connection.getAbmTokenNotAfter().isAfter(now);
        boolean apnsCertificateValid = connection.getApnsCertificateNotAfter() != null
                && connection.getApnsCertificateNotAfter().isAfter(now);
        if (abmTokenValid && apnsCertificateValid) {
            connection.setStatus(AppleConnectionStatus.CONNECTED);
            connection.setLastError(null);
        }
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
