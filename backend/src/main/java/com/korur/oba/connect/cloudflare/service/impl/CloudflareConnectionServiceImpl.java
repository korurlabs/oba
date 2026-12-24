package com.korur.oba.connect.cloudflare.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.constant.CloudflareConnectionConstant;
import com.korur.oba.connect.cloudflare.constant.service.CloudflareConnectionServiceLogConstant;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionCreateRequest;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionUpdateRequest;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;
import com.korur.oba.connect.cloudflare.exception.ExceptionDomainCloudflareError;
import com.korur.oba.connect.cloudflare.mapper.CloudflareConnectionMapper;
import com.korur.oba.connect.cloudflare.repository.CloudflareConnectionRepository;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionService;
import com.korur.oba.connect.cloudflare.validator.CloudflareConnectionValidator;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Writes an organization's Cloudflare connection; see {@link CloudflareConnectionService}.
 *
 * Bigger picture:
 * The admin's writes run behind the ADMIN role the access interceptor checks and load the connection by id
 * and organization, so another organization's connection reads as missing. Each write records its audit
 * row in its own transaction through {@link AuditService#logInCurrentTransaction}, so a refused or
 * rolled-back write leaves no row and a committed one always has its row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class CloudflareConnectionServiceImpl implements CloudflareConnectionService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CloudflareConnectionServiceImpl.class);

    private final CloudflareConnectionRepository cloudflareConnectionRepository;
    private final CloudflareConnectionMapper cloudflareConnectionMapper;
    private final CloudflareConnectionValidator cloudflareConnectionValidator;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public CloudflareConnectionResponse createConnection(User actor, UUID organizationId,
                                                         CloudflareConnectionCreateRequest request) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, CloudflareConnectionServiceLogConstant.CONNECTION_CREATING);
        // An organization has one connection; a second create is refused.
        cloudflareConnectionValidator.ensureNoConnectionYet(organizationId);
        // An Access application decides one organization only, so no other connection may hold its tag.
        cloudflareConnectionValidator.ensureAccessApplicationFree(request.audTag(), null);
        // A new connection is owned by the organization of the request.
        CloudflareConnection connection = cloudflareConnectionMapper.toEntity(organizationId, request);
        // The admin who connected the account is kept as its creator.
        connection.setCreatedById(actor.getId());
        // Write at once, so a concurrent write that won the race answers the same conflict.
        connection = saveConnection(connection);
        // One audit row with the trusted application, committed with the connection.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                CloudflareConnectionConstant.AUDIT_ACTION_CONNECTION_CREATED,
                CloudflareConnectionConstant.AUDIT_ENTITY_TYPE, connection.getId(), null,
                cloudflareConnectionMapper.toAuditValues(connection)));
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CloudflareConnectionServiceLogConstant.CONNECTION_CREATED,
                connection.getId());
        return cloudflareConnectionMapper.toResponse(connection);
    }

    @Override
    @Transactional
    public CloudflareConnectionResponse updateConnection(User actor, UUID organizationId, UUID connectionId,
                                                         CloudflareConnectionUpdateRequest request) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, CloudflareConnectionServiceLogConstant.CONNECTION_UPDATING,
                connectionId, request.version());
        // A connection of another organization answers like a missing one; the row lock makes a second
        // write of the same connection wait for this one.
        CloudflareConnection connection = cloudflareConnectionValidator.ensureConnectionExistsForUpdate(
                organizationId, connectionId);
        // An admin who edited an older version would overwrite a newer change.
        cloudflareConnectionValidator.ensureVersion(connection, request.version());
        // The new Access application may not be held by another connection.
        cloudflareConnectionValidator.ensureAccessApplicationFree(request.audTag(), connectionId);
        // What the connection trusted before, for the audit row.
        Map<String, Object> oldValues = cloudflareConnectionMapper.toAuditValues(connection);
        // Replace both values.
        cloudflareConnectionMapper.updateEntity(connection, request);
        // Write at once, which raises the version.
        connection = saveConnection(connection);
        // One audit row with the values before and after, committed with the change.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                CloudflareConnectionConstant.AUDIT_ACTION_CONNECTION_UPDATED,
                CloudflareConnectionConstant.AUDIT_ENTITY_TYPE, connectionId, oldValues,
                cloudflareConnectionMapper.toAuditValues(connection)));
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CloudflareConnectionServiceLogConstant.CONNECTION_UPDATED,
                connectionId, connection.getVersion());
        return cloudflareConnectionMapper.toResponse(connection);
    }

    @Override
    @Transactional
    public void deleteConnection(User actor, UUID organizationId, UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, CloudflareConnectionServiceLogConstant.CONNECTION_DELETING,
                connectionId);
        // A connection of another organization answers like a missing one.
        CloudflareConnection connection = cloudflareConnectionValidator.ensureConnectionExistsForUpdate(
                organizationId, connectionId);
        // What the connection trusted, for the audit row, read before the row is gone.
        Map<String, Object> deletedValues = cloudflareConnectionMapper.toAuditValues(connection);
        // Delete the connection; posture requests of its Access application now find no organization.
        cloudflareConnectionRepository.delete(connection);
        // One audit row with what was deleted, committed with the delete.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                CloudflareConnectionConstant.AUDIT_ACTION_CONNECTION_DELETED,
                CloudflareConnectionConstant.AUDIT_ENTITY_TYPE, connectionId, deletedValues, null));
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CloudflareConnectionServiceLogConstant.CONNECTION_DELETED,
                connectionId);
    }

    // Saves and flushes, so a unique value a concurrent write took first answers the same 409 as the
    // validator's check; any other constraint is a fault and is thrown on.
    private CloudflareConnection saveConnection(CloudflareConnection connection) {
        // A new connection has no id until it is saved; the saved line below names it.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, CloudflareConnectionServiceLogConstant.CONNECTION_SAVING);
        try {
            // Write and flush now, so a unique value taken first fails here and not at commit.
            CloudflareConnection savedConnection = cloudflareConnectionRepository.saveAndFlush(connection);
            // The saved row carries its id and version.
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, CloudflareConnectionServiceLogConstant.CONNECTION_SAVED,
                    savedConnection.getId(), savedConnection.getVersion());
            return savedConnection;
        } catch (DataIntegrityViolationException exception) {
            // Find the name of the violated constraint in the cause chain.
            String violatedConstraint = null;
            Throwable cause = exception;
            while (cause != null && violatedConstraint == null) {
                // Hibernate's violation carries the constraint name; other causes are passed by.
                if (cause instanceof ConstraintViolationException violation) {
                    violatedConstraint = violation.getConstraintName();
                }
                cause = cause.getCause();
            }
            // A concurrent create of the same organization won.
            if (CloudflareConnectionConstant.ORGANIZATION_UNIQUE_CONSTRAINT.equalsIgnoreCase(violatedConstraint)) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        CloudflareConnectionServiceLogConstant.CONNECTION_RACE_LOST, violatedConstraint);
                throw new ConflictException(ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_EXISTS);
            }
            // A concurrent write of another organization took the same Access application.
            if (CloudflareConnectionConstant.AUD_TAG_UNIQUE_CONSTRAINT.equalsIgnoreCase(violatedConstraint)) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        CloudflareConnectionServiceLogConstant.CONNECTION_RACE_LOST, violatedConstraint);
                throw new ConflictException(ExceptionDomainCloudflareError.STA_CLOUDFLARE_ACCESS_APPLICATION_TAKEN);
            }
            // Any other constraint is a fault, not a conflict the admin can resolve.
            throw exception;
        }
    }
}
