package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.pullrequest.service.PullRequestShareQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Validator for evidence lookups, the source of each type, the validity dates and
 * the controls evidence links to.
 */
@Component
@RequiredArgsConstructor
public class ComplianceEvidenceValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceEvidenceValidator.class);

    private final ComplianceEvidenceRepository evidenceRepository;
    private final ComplianceControlRepository controlRepository;
    private final PullRequestShareQueryService pullRequestShareQueryService;
    private final TicketQueryService ticketQueryService;
    private final BackupRunQueryService backupRunQueryService;
    private final LoggingService loggingService;

    /**
     * Ensures the organization has the evidence and returns it. Evidence of another
     * organization is missing evidence, so its existence does not leak.
     *
     * @param organizationId organization of the request
     * @param evidenceId     ID of the evidence
     * @return the evidence
     * @throws NotFoundException if the organization has no evidence with the ID
     */
    public ComplianceEvidence ensureEvidenceExists(UUID organizationId, UUID evidenceId) {
        Optional<ComplianceEvidence> evidence = evidenceRepository.findByIdAndOrganizationId(evidenceId,
                organizationId);
        if (evidence.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceEvidenceExceptionLogConstant.EVIDENCE_NOT_FOUND, evidenceId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_EVIDENCE_FOUND,
                    Map.of(ComplianceEvidenceConstant.FIELD_EVIDENCE_ID, evidenceId));
        }
        return evidence.get();
    }

    /**
     * Ensures evidence with the ID exists in any organization and returns it, for the
     * attachment access check, which compares its organization afterwards.
     *
     * @param evidenceId ID of the evidence
     * @return the evidence
     * @throws NotFoundException if no evidence has the ID
     */
    public ComplianceEvidence ensureEvidenceExistsById(UUID evidenceId) {
        Optional<ComplianceEvidence> evidence = evidenceRepository.findById(evidenceId);
        if (evidence.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceEvidenceExceptionLogConstant.EVIDENCE_NOT_FOUND_BY_ID, evidenceId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_EVIDENCE_FOUND,
                    Map.of(ComplianceEvidenceConstant.FIELD_EVIDENCE_ID, evidenceId));
        }
        return evidence.get();
    }

    /**
     * Ensures valid_until, when set, is not before collected_at, the rule the database
     * check also enforces.
     *
     * @param collectedAt the collection date
     * @param validUntil  the end of validity, or null
     * @throws ValidationException if valid_until is before collected_at
     */
    public void validateValidity(LocalDate collectedAt, LocalDate validUntil) {
        if (validUntil == null || !validUntil.isBefore(collectedAt)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceEvidenceExceptionLogConstant.EVIDENCE_VALIDITY_INVALID, collectedAt, validUntil);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_VALIDITY_INVALID,
                Map.of(ComplianceEvidenceConstant.FIELD_VALID_UNTIL, validUntil));
    }

    /**
     * Ensures the request names exactly the source of its type: the ID that matches
     * the type is set and the others are null, and a FILE item names none.
     *
     * @param request the evidence request
     * @throws ValidationException if the source IDs do not match the type
     */
    public void validateSourceMatchesType(ComplianceEvidenceRequest request) {
        ComplianceEvidenceType type = request.type();
        boolean pullRequestGiven = request.pullRequestId() != null;
        boolean ticketGiven = request.ticketId() != null;
        boolean backupRunGiven = request.backupRunId() != null;
        boolean matches = pullRequestGiven == (type == ComplianceEvidenceType.PULL_REQUEST)
                && ticketGiven == (type == ComplianceEvidenceType.TICKET)
                && backupRunGiven == (type == ComplianceEvidenceType.BACKUP_RUN);
        if (matches) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceEvidenceExceptionLogConstant.EVIDENCE_SOURCE_MISMATCH, type, request.pullRequestId(),
                request.ticketId(), request.backupRunId());
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID,
                Map.of(ComplianceEvidenceConstant.FIELD_TYPE, type));
    }

    /**
     * Ensures the pull request share is a live share of the organization and returns it.
     *
     * @param organizationId organization of the request
     * @param shareId        ID of the share
     * @return the share
     * @throws ValidationException if the organization has no live share with the ID
     */
    public PullRequestShare ensurePullRequestShare(UUID organizationId, UUID shareId) {
        Optional<PullRequestShare> share = pullRequestShareQueryService.findShare(organizationId, shareId);
        if (share.isEmpty()) {
            throw sourceNotFound(ComplianceEvidenceType.PULL_REQUEST, shareId, organizationId);
        }
        return share.get();
    }

    /**
     * Ensures the ticket is a live ticket on a board of the organization and returns
     * it. A ticket has no organization column, so its board decides.
     *
     * @param organizationId organization of the request
     * @param ticketId       ID of the ticket
     * @return the ticket
     * @throws ValidationException if the organization has no live ticket with the ID
     */
    public Ticket ensureTicket(UUID organizationId, UUID ticketId) {
        Optional<Ticket> ticket = ticketQueryService.findEntityById(ticketId);
        if (ticket.isEmpty() || !organizationId.equals(ticket.get().getBoard().getOrganizationId())) {
            throw sourceNotFound(ComplianceEvidenceType.TICKET, ticketId, organizationId);
        }
        return ticket.get();
    }

    /**
     * Purpose:
     * Ensures the backup run is a live run of the organization, with its source locked,
     * and returns it.
     *
     * Bigger picture:
     * A source delete hides the source and its runs after it found no live evidence on
     * them. To keep live evidence from pointing at a hidden run, this check locks the
     * run's source row, which the delete locks before its evidence check, and then reads
     * the run again: a delete that finished while this waited leaves the source or the
     * run deleted, and the request is refused as if the run were missing. Must run
     * inside the read-write transaction of the evidence write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param runId          ID of the run
     * @return the run, read after its source was locked
     * @throws ValidationException if the organization has no live run with the ID, or its source is deleted
     */
    public BackupRun ensureBackupRun(UUID organizationId, UUID runId) {
        Optional<BackupRun> run = backupRunQueryService.findRun(organizationId, runId);
        if (run.isEmpty()) {
            throw sourceNotFound(ComplianceEvidenceType.BACKUP_RUN, runId, organizationId);
        }

        // Liveness is read again after the lock: the first read may predate a delete
        // that committed while this request waited for the source row.
        boolean sourceLive = backupRunQueryService.lockLiveSource(organizationId, run.get().getSourceId());
        Optional<BackupRun> liveRun = backupRunQueryService.findRun(organizationId, runId);
        if (!sourceLive || liveRun.isEmpty()) {
            throw sourceNotFound(ComplianceEvidenceType.BACKUP_RUN, runId, organizationId);
        }
        return liveRun.get();
    }

    /**
     * Ensures every ID is a control of the organization and returns those controls by
     * number. Duplicate IDs count once.
     *
     * @param organizationId organization of the request
     * @param controlIds     the control IDs
     * @return the controls, by number; empty for no IDs
     * @throws ValidationException if an ID is no control of the organization, naming the IDs
     */
    public List<ComplianceControl> ensureControlsExist(UUID organizationId, Collection<UUID> controlIds) {
        Set<UUID> wanted = new LinkedHashSet<>(controlIds);
        List<ComplianceControl> controls = new ArrayList<>();
        if (wanted.isEmpty()) {
            return controls;
        }
        controls = controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted);
        if (controls.size() == wanted.size()) {
            return controls;
        }

        for (ComplianceControl control : controls) {
            wanted.remove(control.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceEvidenceExceptionLogConstant.EVIDENCE_CONTROLS_NOT_FOUND, wanted, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND,
                Map.of(ComplianceEvidenceConstant.FIELD_CONTROL_IDS, new ArrayList<>(wanted)));
    }

    /**
     * Logs a source that is not of the organization and builds the error the client
     * shows on the source.
     */
    private ValidationException sourceNotFound(ComplianceEvidenceType type, UUID sourceId, UUID organizationId) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceEvidenceExceptionLogConstant.EVIDENCE_SOURCE_NOT_FOUND, type, sourceId, organizationId);
        return new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID,
                Map.of(ComplianceEvidenceConstant.FIELD_TYPE, type, ComplianceEvidenceConstant.FIELD_SOURCE_ID,
                        sourceId));
    }
}
