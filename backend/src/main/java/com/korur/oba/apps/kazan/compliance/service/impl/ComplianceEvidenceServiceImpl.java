package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceEvidenceServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceControlsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;
import com.korur.oba.shrine.storage.service.attachment.AttachmentService;

/**
 * Implements writes to an organization's evidence.
 *
 * A create or an update checks that the request names exactly the source of its
 * type and that the source belongs to the organization, then sets that one source
 * and clears the others. A create takes the next number from the organization's
 * evidence counter, whose upsert holds the settings row lock until the transaction
 * ends, and reads the prefix after that lock; number and key are set before the
 * evidence is first flushed. A delete removes the files of the evidence from shrine
 * storage with the row.
 *
 * The organization ADMIN role is checked once per request by the access
 * interceptor, and evidence, sources and controls of another organization read as
 * missing.
 */
@Service
@RequiredArgsConstructor
public class ComplianceEvidenceServiceImpl implements ComplianceEvidenceService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceEvidenceServiceImpl.class);

    private final ComplianceEvidenceRepository evidenceRepository;
    private final ComplianceEvidenceMapper evidenceMapper;
    private final ComplianceEvidenceValidator evidenceValidator;
    private final ComplianceEvidenceQueryService evidenceQueryService;
    private final ComplianceSettingService settingService;
    private final ComplianceSettingQueryService settingQueryService;
    private final AttachmentService attachmentService;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public ComplianceEvidenceResponse createEvidence(User user, UUID organizationId,
                                                     ComplianceEvidenceRequest request) {
        validateRequest(request);
        ComplianceEvidence evidence = evidenceMapper.toEntity(request);
        applySource(organizationId, evidence, request);

        int number = settingService.nextEvidenceNumber(organizationId);
        String prefix = settingQueryService.getEvidenceKeyPrefix(organizationId);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceEvidenceConstant.KEY_FORMAT, prefix, number);

        evidence.setOrganizationId(organizationId);
        evidence.setNumber(number);
        evidence.setKey(key);
        evidence.setCollectedBy(user);
        evidence.setCreatedBy(user);
        evidence.setUpdatedBy(user);
        evidence = evidenceRepository.saveAndFlush(evidence);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_CREATED, evidence.getId(), organizationId, key,
                evidence.getType());

        return evidenceQueryService.toResponse(organizationId, evidence);
    }

    @Override
    @Transactional
    public ComplianceEvidenceResponse updateEvidence(User user, UUID organizationId, UUID evidenceId,
                                                     ComplianceEvidenceRequest request) {
        ComplianceEvidence evidence = evidenceValidator.ensureEvidenceExists(organizationId, evidenceId);
        validateRequest(request);

        evidenceMapper.updateEntity(evidence, request);
        applySource(organizationId, evidence, request);
        evidence.setUpdatedBy(user);
        evidence = evidenceRepository.saveAndFlush(evidence);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_UPDATED, evidenceId, organizationId,
                evidence.getType());

        return evidenceQueryService.toResponse(organizationId, evidence);
    }

    @Override
    @Transactional
    public void deleteEvidence(User user, UUID organizationId, UUID evidenceId) {
        ComplianceEvidence evidence = evidenceValidator.ensureEvidenceExists(organizationId, evidenceId);

        attachmentService.deleteAttachmentsByEntity(StorageEntityType.EVIDENCE, evidenceId);
        // Hibernate deletes the control links the evidence owns.
        evidenceRepository.delete(evidence);
        evidenceRepository.flush();

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_DELETED, evidenceId, organizationId);
    }

    @Override
    @Transactional
    public ComplianceEvidenceResponse setEvidenceControls(User user, UUID organizationId, UUID evidenceId,
                                                          ComplianceEvidenceControlsRequest request) {
        ComplianceEvidence evidence = evidenceValidator.ensureEvidenceExists(organizationId, evidenceId);
        List<ComplianceControl> controls = evidenceValidator.ensureControlsExist(organizationId,
                request.controlIds());

        evidence.getControls().clear();
        evidence.getControls().addAll(controls);
        evidence.setUpdatedBy(user);
        evidence = evidenceRepository.saveAndFlush(evidence);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_CONTROLS_SET, evidenceId, organizationId,
                controls.size());

        return evidenceQueryService.toResponse(organizationId, evidence);
    }

    /**
     * Checks the rules of a request that need no lookup: the source IDs against the
     * type and the validity dates.
     */
    private void validateRequest(ComplianceEvidenceRequest request) {
        evidenceValidator.validateSourceMatchesType(request);
        evidenceValidator.validateValidity(request.collectedAt(), request.validUntil());
    }

    /**
     * Sets the one source the type names, checked against the organization, and clears
     * the others.
     */
    private void applySource(UUID organizationId, ComplianceEvidence evidence, ComplianceEvidenceRequest request) {
        evidence.setPullRequest(null);
        evidence.setTicket(null);
        evidence.setBackupRun(null);
        if (request.type() == ComplianceEvidenceType.PULL_REQUEST) {
            evidence.setPullRequest(evidenceValidator.ensurePullRequestShare(organizationId, request.pullRequestId()));
        } else if (request.type() == ComplianceEvidenceType.TICKET) {
            evidence.setTicket(evidenceValidator.ensureTicket(organizationId, request.ticketId()));
        } else if (request.type() == ComplianceEvidenceType.BACKUP_RUN) {
            evidence.setBackupRun(evidenceValidator.ensureBackupRun(organizationId, request.backupRunId()));
        }
    }
}
