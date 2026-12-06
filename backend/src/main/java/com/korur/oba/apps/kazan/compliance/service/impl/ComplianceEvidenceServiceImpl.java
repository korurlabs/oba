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
 * Purpose:
 * Implements {@link ComplianceEvidenceService}: the writes to an organization's
 * evidence.
 *
 * Bigger picture:
 * A create or an update checks that the request names exactly the source of its
 * type and that the source belongs to the organization, then sets that one source
 * and clears the others. A create takes the next number from the organization's
 * evidence counter, whose upsert holds the settings row lock until the transaction
 * ends, and reads the prefix after that lock; number and key are set before the
 * evidence is first flushed. A delete removes the files of the evidence from shrine
 * storage with the row. The organization ADMIN role is checked once per request by
 * the access interceptor, and evidence, sources and controls of another
 * organization read as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceEvidenceServiceImpl implements ComplianceEvidenceService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceEvidenceServiceImpl.class);

    // Saves and deletes the organization's evidence.
    private final ComplianceEvidenceRepository evidenceRepository;

    // Copies the request fields onto a new or existing evidence item.
    private final ComplianceEvidenceMapper evidenceMapper;

    // Checks the evidence, its source, its validity dates and its controls.
    private final ComplianceEvidenceValidator evidenceValidator;

    // Builds the answer of a write in the same shape as a list row.
    private final ComplianceEvidenceQueryService evidenceQueryService;

    // Hands out the next evidence number under the settings row lock.
    private final ComplianceSettingService settingService;

    // Reads the evidence key prefix in force for the organization.
    private final ComplianceSettingQueryService settingQueryService;

    // Removes the files of a deleted evidence item from shrine storage.
    private final AttachmentService attachmentService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Creates an evidence item of the organization with the next key of its evidence counter.
     *
     * Step 1 - Validate the request and set the source:
     * The source IDs must match the type and the validity must not end before the
     * collection date. The request is mapped to a new item, and the one source the type
     * names is looked up in the organization and set, before any number is taken, so a
     * refused request never uses up a number.
     *
     * Step 2 - Take the next number and build the key:
     * The number comes from the organization's evidence counter, whose upsert holds the
     * settings row lock until the transaction ends, so two creates at once never get the
     * same number. The prefix is read after that lock and the key is formatted with
     * Locale.ROOT, so its digits stay ASCII whatever the server's locale.
     *
     * Step 3 - Store the evidence:
     * Organization, number, key, collector, creator and last editor are set before the
     * first flush, so the row is never written without them.
     *
     * Step 4 - Log the create and return the evidence:
     * The create is logged with its key and type, and the answer has the same shape as
     * a list row.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who creates the evidence and is recorded as its collector
     * @param organizationId the organization of the request
     * @param request        the evidence fields and its one source
     * @return the created evidence
     */
    @Override
    @Transactional
    public ComplianceEvidenceResponse createEvidence(User user, UUID organizationId,
                                                     ComplianceEvidenceRequest request) {
        // 1. Validate the request and set the source
        validateRequest(request);
        ComplianceEvidence evidence = evidenceMapper.toEntity(request);
        applySource(organizationId, evidence, request);

        // 2. Take the next number and build the key
        int number = settingService.nextEvidenceNumber(organizationId);
        String prefix = settingQueryService.getEvidenceKeyPrefix(organizationId);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceEvidenceConstant.KEY_FORMAT, prefix, number);

        // 3. Store the evidence
        evidence.setOrganizationId(organizationId);
        evidence.setNumber(number);
        evidence.setKey(key);
        evidence.setCollectedBy(user);
        evidence.setCreatedBy(user);
        evidence.setUpdatedBy(user);
        evidence = evidenceRepository.saveAndFlush(evidence);

        // 4. Log the create and return the evidence
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_CREATED, evidence.getId(), organizationId, key,
                evidence.getType());

        return evidenceQueryService.toResponse(organizationId, evidence);
    }

    /**
     * Purpose:
     * Replaces the fields and the source of an evidence item of the organization; the
     * key, number and collector stay.
     *
     * Bigger picture:
     * The request is checked by the same rules as a create, and the source is set again
     * from the type, so a type change never leaves the old source behind.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence item
     * @param request        the new evidence fields and its one source
     * @return the updated evidence
     */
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

    /**
     * Purpose:
     * Deletes an evidence item of the organization with its files.
     *
     * Bigger picture:
     * The files of a FILE item are removed from shrine storage first, so no file is
     * left without its evidence; the control links the evidence owns go with it. The
     * number is never reused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who deletes
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence item
     */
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

    /**
     * Purpose:
     * Replaces the controls an evidence item of the organization proves with the given
     * list.
     *
     * Bigger picture:
     * Every ID must name a control of the organization, or the whole replace is refused
     * naming the foreign IDs, so evidence never proves another organization's control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence item
     * @param request        the IDs of the controls the evidence proves from now on
     * @return the evidence with its new controls
     */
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
     * Purpose:
     * Checks the rules of a request that need no lookup: the source IDs against the
     * type and the validity dates.
     *
     * Bigger picture:
     * Runs before any lookup or number, so a malformed request is refused cheaply and
     * the same way for a create and an update.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param request the evidence fields and its one source
     */
    private void validateRequest(ComplianceEvidenceRequest request) {
        evidenceValidator.validateSourceMatchesType(request);
        evidenceValidator.validateValidity(request.collectedAt(), request.validUntil());
    }

    /**
     * Purpose:
     * Sets the one source the type names, checked against the organization, and clears
     * the others.
     *
     * Bigger picture:
     * An evidence item has exactly one source, as the table check asks, so the other two
     * are cleared first; a FILE item has none, its files live in shrine.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param evidence       the evidence item to set the source on
     * @param request        the type and the source IDs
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
