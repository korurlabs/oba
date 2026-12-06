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
 * Purpose:
 * Checks evidence lookups, the source each evidence type names, the validity dates and the controls an evidence item
 * proves.
 *
 * Bigger picture:
 * Holds the business rules of the evidence register, so the evidence services ask one place. A source lives in another
 * domain (pull request shares, tickets, backup runs), so each check reads it through that domain's query service and
 * compares the organization here; the link columns carry no organization of their own.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
@RequiredArgsConstructor
public class ComplianceEvidenceValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceEvidenceValidator.class);

    // Reads evidence items, scoped by organization or by ID alone.
    private final ComplianceEvidenceRepository evidenceRepository;

    // Reads the controls an evidence item is linked to.
    private final ComplianceControlRepository controlRepository;

    // Reads pull request shares for PULL_REQUEST evidence.
    private final PullRequestShareQueryService pullRequestShareQueryService;

    // Reads tickets for TICKET evidence.
    private final TicketQueryService ticketQueryService;

    // Reads backup runs and locks their source for BACKUP_RUN evidence.
    private final BackupRunQueryService backupRunQueryService;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization has the evidence and returns it. Evidence of another organization is missing evidence,
     * so its existence does not leak.
     *
     * Bigger picture:
     * Used by the evidence reads and writes that name one item. The lookup is scoped by organization, which keeps one
     * tenant from reading or changing another tenant's evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param evidenceId ID of the evidence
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
     * Purpose:
     * Ensures evidence with the ID exists in any organization and returns it, for the attachment access check, which
     * compares its organization afterwards.
     *
     * Bigger picture:
     * The shared attachment endpoints resolve an EVIDENCE entity before they know its organization, so this lookup is
     * not scoped; a deleted item reads as missing, which is what makes its files unreachable.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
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
     * Purpose:
     * Ensures valid_until, when set, is not before collected_at, the rule the database check also enforces.
     *
     * Bigger picture:
     * Checked before an item is saved, so the client gets a 422 naming the field instead of a database error. Validity
     * tells an auditor until when the evidence still proves its controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param collectedAt the collection date
     * @param validUntil the end of validity, or null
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
     * Purpose:
     * Ensures the request names exactly the source of its type: the ID that matches the type is set and the others are
     * null, and a FILE item names none.
     *
     * Bigger picture:
     * Runs before any source is read, so an item never points at a source its type does not show. The database check
     * enforces the same shape.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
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
     * Purpose:
     * Ensures the pull request share is a live share of the organization and returns it.
     *
     * Bigger picture:
     * Used when a PULL_REQUEST item is created or updated, so the evidence never cites a share of another organization
     * or a share that is gone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param shareId ID of the share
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
     * Purpose:
     * Ensures the ticket is a live ticket on a board of the organization and returns it. A ticket has no organization
     * column, so its board decides.
     *
     * Bigger picture:
     * Used when a TICKET item is created or updated, so the evidence never cites work of another organization. A ticket
     * of another organization reads as missing, so its existence does not leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param ticketId ID of the ticket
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
     * Purpose:
     * Ensures every ID is a control of the organization and returns those controls by number. Duplicate IDs count once.
     *
     * Bigger picture:
     * Used before the controls an item proves are replaced, so a link never points at a control of another
     * organization. The missing IDs travel in the error values, so the client can mark the wrong ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param controlIds the control IDs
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
     * Purpose:
     * Logs a source that is not of the organization and builds the error the client shows on the source.
     *
     * Bigger picture:
     * Shared by the three source checks, so a missing, deleted and foreign source all answer the same 422 and the log
     * line always carries the type and the ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param type the evidence type whose source was named
     * @param sourceId ID of the named source
     * @param organizationId organization of the request
     * @return the error to throw, naming the type and the source
     */
    private ValidationException sourceNotFound(ComplianceEvidenceType type, UUID sourceId, UUID organizationId) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceEvidenceExceptionLogConstant.EVIDENCE_SOURCE_NOT_FOUND, type, sourceId, organizationId);
        return new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID,
                Map.of(ComplianceEvidenceConstant.FIELD_TYPE, type, ComplianceEvidenceConstant.FIELD_SOURCE_ID,
                        sourceId));
    }
}
