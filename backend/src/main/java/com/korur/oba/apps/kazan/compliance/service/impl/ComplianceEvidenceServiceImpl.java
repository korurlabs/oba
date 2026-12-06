package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceEvidenceServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceControlsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapperHelper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceLinkReplacement;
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
 * evidence is first flushed. A delete only marks the evidence deleted: its control
 * links and its files stay, and shrine refuses the files of deleted evidence. The
 * organization ADMIN role is checked once per request by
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

    // Checks the evidence, its version, its source and its validity dates.
    private final ComplianceEvidenceValidator evidenceValidator;

    // Resolves the requested control IDs and applies them to the evidence's control set.
    private final ComplianceEvidenceMapperHelper evidenceMapperHelper;

    // Builds the answer of a write in the same shape as a list row.
    private final ComplianceEvidenceQueryService evidenceQueryService;

    // Hands out the next evidence number under the settings row lock.
    private final ComplianceSettingService settingService;

    // Reads the evidence key prefix in force for the organization.
    private final ComplianceSettingQueryService settingQueryService;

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
                                                     ComplianceEvidenceCreateRequest request) {
        // 1. Validate the request and set the source
        evidenceValidator.validateSourceMatchesType(request.type(), request.pullRequestId(), request.ticketId(),
                request.backupRunId());
        evidenceValidator.validateValidity(request.collectedAt(), request.validUntil());
        ComplianceEvidence evidence = evidenceMapper.toEntity(request);
        applySource(organizationId, evidence, request.type(), request.pullRequestId(), request.ticketId(),
                request.backupRunId());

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
     * from the type, so a type change never leaves the old source behind. The version
     * the client read must be the stored one, checked by
     * {@link ComplianceEvidenceValidator#ensureVersion}, so an edit from an older screen
     * is refused with 409 instead of overwriting a newer change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence item
     * @param request        the new evidence fields, its one source and the version they are based on
     * @return the updated evidence
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the evidence changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceEvidenceResponse updateEvidence(User user, UUID organizationId, UUID evidenceId,
                                                     ComplianceEvidenceUpdateRequest request) {
        // Load the evidence of this organization and refuse the edit when someone saved it after this client read it.
        ComplianceEvidence evidence = evidenceValidator.ensureEvidenceExists(organizationId, evidenceId);
        evidenceValidator.ensureVersion(organizationId, evidence, request.version());

        // The same rules as a create: the source IDs fit the type and the validity does not end before collection.
        evidenceValidator.validateSourceMatchesType(request.type(), request.pullRequestId(), request.ticketId(),
                request.backupRunId());
        evidenceValidator.validateValidity(request.collectedAt(), request.validUntil());

        evidenceMapper.updateEntity(evidence, request);
        applySource(organizationId, evidence, request.type(), request.pullRequestId(), request.ticketId(),
                request.backupRunId());
        evidence.setUpdatedBy(user);
        evidence = evidenceRepository.saveAndFlush(evidence);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_UPDATED, evidenceId, organizationId,
                evidence.getType());

        return evidenceQueryService.toResponse(organizationId, evidence);
    }

    /**
     * Purpose:
     * Soft deletes an evidence item of the organization.
     *
     * Bigger picture:
     * Only the evidence row is marked deleted. Its control links and its files stay in
     * the database, so the record an audit cited is kept; the evidence reads and
     * shrine refuses its files from then on. The number is never reused.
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

        // Marks only the evidence as deleted. A JPA delete would also remove the
        // control link rows the evidence owns.
        evidenceRepository.deleteByIdWithoutRelations(evidence.getId());

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_DELETED, evidenceId, organizationId);
    }

    /**
     * Replaces the controls an evidence item of the organization proves with the given
     * list.
     *
     * Step 1 - Load the evidence and check its version:
     * The evidence must belong to the organization, and the version the client read
     * must be the stored one, checked by {@link ComplianceEvidenceValidator#ensureVersion};
     * a change of the links bumps the version, so the second of two replaces based on the
     * same version is refused with 409 instead of silently dropping the first one's links.
     *
     * Step 2 - Replace the controls:
     * One {@link ComplianceEvidenceMapperHelper#replaceControls} call resolves the IDs,
     * which must all name controls of the organization or the whole replace is refused
     * naming the foreign IDs, so evidence never proves another organization's control.
     *
     * Step 3 - Save, log and return the evidence:
     * The caller is recorded as the last editor, the counts are logged, and the answer
     * has the same shape as a list row, with the bumped version.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence item
     * @param request        the IDs of the controls the evidence proves from now on, and the evidence version they are
     *                       based on
     * @return the evidence with its new controls
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the evidence changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceEvidenceResponse setEvidenceControls(User user, UUID organizationId, UUID evidenceId,
                                                          ComplianceEvidenceControlsRequest request) {
        // 1. Load the evidence and check its version
        ComplianceEvidence evidence = evidenceValidator.ensureEvidenceExists(organizationId, evidenceId);
        evidenceValidator.ensureVersion(organizationId, evidence, request.version());

        // 2. Replace the controls
        ComplianceLinkReplacement<ComplianceControl> change = evidenceMapperHelper.replaceControls(organizationId,
                evidence, request.controlIds());

        // 3. Save, log and return the evidence
        evidence.setUpdatedBy(user);
        evidence = evidenceRepository.saveAndFlush(evidence);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_CONTROLS_SET, evidenceId, organizationId,
                change.linked().size(), change.added(), change.removed());

        return evidenceQueryService.toResponse(organizationId, evidence);
    }

    /**
     * Purpose:
     * Sets the one source the type names, checked against the organization, and clears
     * the others.
     *
     * Bigger picture:
     * An evidence item has exactly one source, as the table check asks, so the other two
     * are cleared first; a FILE item has none, its files live in shrine. Takes the
     * fields rather than a request, so a create and an update share it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param evidence       the evidence item to set the source on
     * @param type           the evidence type, which names the one source
     * @param pullRequestId  the pull request share of a PULL_REQUEST item, or null
     * @param ticketId       the ticket of a TICKET item, or null
     * @param backupRunId    the backup run of a BACKUP_RUN item, or null
     */
    private void applySource(UUID organizationId, ComplianceEvidence evidence, ComplianceEvidenceType type,
                             UUID pullRequestId, UUID ticketId, UUID backupRunId) {
        evidence.setPullRequest(null);
        evidence.setTicket(null);
        evidence.setBackupRun(null);
        // Goal: every item points at exactly the source its type names, and never at another organization's source.
        // Each branch looks up the one source of its type in the organization; a FILE item matches none and keeps none.
        if (type == ComplianceEvidenceType.PULL_REQUEST) {
            // A PULL_REQUEST item cites a pull request share of this organization.
            evidence.setPullRequest(evidenceValidator.ensurePullRequestShare(organizationId, pullRequestId));
        } else if (type == ComplianceEvidenceType.TICKET) {
            // A TICKET item cites a ticket on a board of this organization.
            evidence.setTicket(evidenceValidator.ensureTicket(organizationId, ticketId));
        } else if (type == ComplianceEvidenceType.BACKUP_RUN) {
            // A BACKUP_RUN item cites a run of a backup source of this organization.
            evidence.setBackupRun(evidenceValidator.ensureBackupRun(organizationId, backupRunId));
        }
    }
}
