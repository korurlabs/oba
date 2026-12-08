package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceEvidenceServiceLogConstant.*;

import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Implements {@link ComplianceEvidenceService}: the writes to an organization's
 * evidence.
 *
 * Bigger picture:
 * A create or an update checks that the request names exactly the source of its
 * type and that the source belongs to the organization, then sets that one source
 * and clears the others. A create takes the next number from the organization's
 * evidence counter, whose upsert holds the key sequence row lock until the transaction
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

    // Hands out the next evidence number under the key sequence row lock.
    private final KeySequenceService keySequenceService;

    // Reads the evidence key prefix in force for the organization.
    private final KeySequenceQueryService keySequenceQueryService;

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
     * key sequence row lock until the transaction ends, so two creates at once never get the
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
     * @updated 2026-12-07
     * @param user           the admin who creates the evidence and is recorded as its collector
     * @param organizationId the organization of the request
     * @param request        the evidence fields and its one source
     * @return the created evidence
     */
    @Override
    @Transactional
    public ComplianceEvidenceDetailResponse createEvidence(User user, UUID organizationId,
                                                           ComplianceEvidenceCreateRequest request) {
        // Record who starts to create which type of evidence in which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_CREATING, user.getId(), organizationId,
                request.type());

        // 1. Validate the request and set the source
        // Refuse a source that does not fit the type, and a validity that ends before the collection.
        evidenceValidator.validateSourceMatchesType(request.type(), request.pullRequestId(), request.ticketId(),
                request.backupRunId());
        evidenceValidator.validateValidity(request.collectedAt(), request.validUntil());
        // Copy the request onto a new item, clean its texts and point it at the one source its type names.
        ComplianceEvidence evidence = evidenceMapper.toEntity(request);
        normalizeTexts(evidence);
        applySource(user, organizationId, evidence, request.type(), request.pullRequestId(), request.ticketId(),
                request.backupRunId());

        // 2. Take the next number and build the key
        // The counter's upsert holds the key sequence row lock, so two creates at once never get the same number.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.EVIDENCE);
        // Read the prefix after that lock, so the key uses the prefix in force at the moment of the number.
        String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE);

        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceEvidenceConstant.KEY_FORMAT, prefix, number);

        // 3. Store the evidence
        // Set every column the row needs before the first flush, so it is never written without them.
        evidence.setOrganizationId(organizationId);
        evidence.setNumber(number);
        evidence.setKey(key);
        evidence.setCollectedById(user.getId());
        evidence.setCreatedById(user.getId());
        evidence.setUpdatedById(user.getId());
        evidence = evidenceRepository.saveAndFlush(evidence);

        // 4. Log the create and return the evidence
        // Record the key and type the evidence was stored with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_CREATED, evidence.getId(), organizationId, key,
                evidence.getType());
        // Answer in the same shape as a list row, so the screen needs no second read.
        return evidenceQueryService.toDetailResponse(user, organizationId, evidence);
    }

    /**
     * Replaces the fields, the source and the controls of an evidence item of the
     * organization; the key, number and collector stay.
     *
     * Step 1 - Load the evidence and check its version:
     * The evidence must belong to the organization, and the version the client read must
     * be the stored one, checked by {@link ComplianceEvidenceValidator#ensureVersion}, so
     * an edit from an older screen is refused with 409 instead of overwriting a newer
     * change of the fields or the links.
     *
     * Step 2 - Check the request by the create rules:
     * The source IDs must fit the type and the validity must not end before the
     * collection date, as on a create.
     *
     * Step 3 - Copy the fields, the source and the controls:
     * {@link ComplianceEvidenceMapper#updateEntity} copies the client's fields, the source
     * is set again from the type, so a type change never leaves the old source behind,
     * and one {@link ComplianceEvidenceMapperHelper#replaceControls} call makes the
     * controls exactly the requested set. Every control ID must name a control of the
     * organization, or the whole edit is refused naming the foreign IDs, so evidence never
     * proves another organization's control.
     *
     * Step 4 - Save, log and return the evidence:
     * The caller is recorded as the last editor, the save bumps the version, the link
     * counts are logged, and the answer has the same shape as a list row.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence item
     * @param request        the new evidence fields, its one source, the IDs of the controls it proves and the
     *                       version they are based on
     * @return the updated evidence
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the evidence changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceEvidenceDetailResponse updateEvidence(User user, UUID organizationId, UUID evidenceId,
                                                           ComplianceEvidenceUpdateRequest request) {
        // Record who starts to edit which evidence.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_UPDATING, evidenceId, user.getId(),
                organizationId);

        // 1. Load the evidence and check its version
        // Refuse the edit when someone saved the evidence after this client read it.
        ComplianceEvidence evidence = evidenceValidator.ensureEvidenceExists(organizationId, evidenceId);
        evidenceValidator.ensureVersion(organizationId, evidence, request.version());

        // 2. Check the request by the create rules
        // An edit must leave the item as valid as a create would.
        evidenceValidator.validateSourceMatchesType(request.type(), request.pullRequestId(), request.ticketId(),
                request.backupRunId());
        evidenceValidator.validateValidity(request.collectedAt(), request.validUntil());

        // 3. Copy the fields, the source and the controls
        // Copy the new fields, clean the texts, repoint the source and make the control set match the request.
        evidenceMapper.updateEntity(evidence, request);
        normalizeTexts(evidence);
        applySource(user, organizationId, evidence, request.type(), request.pullRequestId(), request.ticketId(),
                request.backupRunId());
        ComplianceLinkReplacementInternal<ComplianceControl> controls = evidenceMapperHelper.replaceControls(
                organizationId, evidence, request.controlIds());

        // 4. Save, log and return the evidence
        // Store the editor of this save.
        evidence.setUpdatedById(user.getId());
        evidence = evidenceRepository.saveAndFlush(evidence);
        // Record the type and how the control links changed.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_UPDATED, evidenceId, organizationId,
                evidence.getType(), controls.linked().size(), controls.added(), controls.removed());
        // Answer in the same shape as a list row, with the new version for the next update.
        return evidenceQueryService.toDetailResponse(user, organizationId, evidence);
    }

    /**
     * Creates the TICKET evidence of a finished drill ticket on the controls the drill proves.
     *
     * Step 1 - Check the validity and build the item:
     * The validity must not end before the collection day. The item cites the ticket directly: the system
     * writes it in the ticket's own organization, so no board visibility check applies.
     *
     * Step 2 - Link the controls:
     * {@link ComplianceEvidenceMapperHelper#replaceControls} makes the controls exactly the drill's ones, and
     * refuses a control of another organization, so evidence never proves another tenant's control.
     *
     * Step 3 - Take the next number and store the item:
     * As on {@link #createEvidence}, the number comes from the organization's evidence counter under its row
     * lock, and the key uses the prefix read after that lock.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the ticket
     * @param ticketId       the finished drill ticket
     * @param collectedById  the person or agent who moved the ticket to DONE
     * @param title          the evidence title
     * @param collectedAt    the completion day
     * @param validUntil     the due date of the next drill, or null for a one-off drill
     * @param controlIds     the controls the drill proves
     * @return the created evidence
     */
    @Override
    @Transactional
    public ComplianceEvidence createDrillEvidence(UUID organizationId, UUID ticketId, UUID collectedById,
                                                  String title, LocalDate collectedAt, LocalDate validUntil,
                                                  Set<UUID> controlIds) {
        // Record which drill ticket records evidence on how many controls, and who finished it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DRILL_EVIDENCE_CREATING, ticketId, collectedById,
                organizationId, controlIds.size());
        // Refuse a validity that ends before the collection, as for any evidence.
        evidenceValidator.validateValidity(collectedAt, validUntil);
        // Build a TICKET item that cites the finished drill ticket, with a cleaned title.
        ComplianceEvidence evidence = evidenceMapper.toEntity(new ComplianceEvidenceCreateRequest(title, null,
                ComplianceEvidenceType.TICKET, null, ticketId, null, collectedAt, validUntil));
        normalizeTexts(evidence);
        evidence.setTicketId(ticketId);
        // Link exactly the controls the drill proves, each a control of this organization.
        evidenceMapperHelper.replaceControls(organizationId, evidence, new ArrayList<>(controlIds));
        // The counter's upsert holds the key sequence row lock, so two creates at once never get the same number.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.EVIDENCE);
        // Read the prefix after that lock, so the key uses the prefix in force at the moment of the number.
        String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceEvidenceConstant.KEY_FORMAT, prefix, number);
        // Set every column the row needs before the first flush, so it is never written without them.
        evidence.setOrganizationId(organizationId);
        evidence.setNumber(number);
        evidence.setKey(key);
        evidence.setCollectedById(collectedById);
        evidence.setCreatedById(collectedById);
        evidence.setUpdatedById(collectedById);
        evidence = evidenceRepository.saveAndFlush(evidence);
        // Record the key the drill's evidence was stored with and how long it proves the controls.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DRILL_EVIDENCE_CREATED, evidence.getId(), ticketId,
                organizationId, key, validUntil);
        return evidence;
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
     * @updated 2026-12-07
     * @param user           the admin who deletes
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence item
     */
    @Override
    @Transactional
    public void deleteEvidence(User user, UUID organizationId, UUID evidenceId) {
        // Record who starts to delete which evidence.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_DELETING, evidenceId, user.getId(),
                organizationId);
        // Load the evidence of this organization, so another organization's item reads as missing.
        ComplianceEvidence evidence = evidenceValidator.ensureEvidenceExists(organizationId, evidenceId);
        // Marks only the evidence as deleted. A JPA delete would also remove the
        // control link rows the evidence owns.
        evidenceRepository.deleteByIdWithoutRelations(evidence.getId());
        // Record that the evidence is gone.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_DELETED, evidenceId, organizationId);
    }

    /**
     * Purpose:
     * Sets the one source the type names, checked against the organization, and clears
     * the others.
     *
     * Bigger picture:
     * An evidence item has exactly one source, as the table check asks, so the other two
     * are cleared first; a FILE item has none, its files live in shrine. Takes the
     * fields rather than a request, so a create and an update share it. A ticket must
     * also be on a board the user can see.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user           the admin who saves the item, whose board memberships decide which tickets they may cite
     * @param organizationId the organization of the request
     * @param evidence       the evidence item to set the source on
     * @param type           the evidence type, which names the one source
     * @param pullRequestId  the pull request share of a PULL_REQUEST item, or null
     * @param ticketId       the ticket of a TICKET item, or null
     * @param backupRunId    the backup run of a BACKUP_RUN item, or null
     */
    private void applySource(User user, UUID organizationId, ComplianceEvidence evidence, ComplianceEvidenceType type,
                             UUID pullRequestId, UUID ticketId, UUID backupRunId) {
        // Clear every source first, so a changed type never keeps the source of the old one.
        evidence.setPullRequestShareId(null);
        evidence.setTicketId(null);
        evidence.setBackupRunId(null);

        // Goal: every item points at exactly the source its type names, and never at another organization's source.
        // Each branch looks up the one source of its type in the organization; a FILE item matches none and keeps none.
        if (type == ComplianceEvidenceType.PULL_REQUEST) {
            // A PULL_REQUEST item cites a pull request share of this organization.
            PullRequestShare share = evidenceValidator.ensurePullRequestShare(organizationId, pullRequestId);
            evidence.setPullRequestShareId(share.getId());
        } else if (type == ComplianceEvidenceType.TICKET) {
            // A TICKET item cites a ticket on a board of this organization that the admin can see.
            Ticket ticket = evidenceValidator.ensureTicket(user.getId(), organizationId, ticketId);
            evidence.setTicketId(ticket.getId());
        } else if (type == ComplianceEvidenceType.BACKUP_RUN) {
            // A BACKUP_RUN item cites a run of a backup source of this organization.
            BackupRun run = evidenceValidator.ensureBackupRun(organizationId, backupRunId);
            evidence.setBackupRunId(run.getId());
        }
    }

    /**
     * Purpose:
     * Normalises the texts the mapper copied onto evidence as sent: strips the required
     * texts (title) and stores a blank optional text (description) as null, stripping the others.
     *
     * Bigger picture:
     * Runs right after the mapper on a create and an update, before any check reads the
     * texts, so the stored values never carry stray whitespace and an optional text has a
     * single empty state that the checks and the clients can rely on.
     * The two rules live in {@link TextUtil#strip} and {@link TextUtil#blankToNull};
     * this method only decides which field gets which.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param evidence the ComplianceEvidence with the request's fields, changed in place
     */
    private static void normalizeTexts(ComplianceEvidence evidence) {
        // The title is required and only stripped; the description has one empty state, null.
        evidence.setTitle(TextUtil.strip(evidence.getTitle()));
        evidence.setDescription(TextUtil.blankToNull(evidence.getDescription()));
    }
}
