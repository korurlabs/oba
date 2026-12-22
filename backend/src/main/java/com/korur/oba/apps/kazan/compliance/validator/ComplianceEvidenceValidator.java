package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.pullrequest.service.PullRequestShareQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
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

    // Reads tickets for TICKET and DRILL evidence.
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
        // Another organization's evidence reads as missing, so its existence does not leak.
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
     * Ensures a client write of an evidence item is based on the version stored now.
     *
     * Bigger picture:
     * Two admins can open the same evidence item and save one after the other. Every client
     * write sends the version it read, from {@link ComplianceEvidence#getVersion()}; when the stored
     * version differs, someone changed the evidence item since, and the write is refused with
     * 409 instead of overwriting that change unseen. A change of its control links bumps the
     * version too, so a stale control replace is refused the same way. The error values carry the
     * stored version, so the client can tell the user to reload. Imports and other
     * server-side writes do not call this check, since they read the evidence item in the same
     * transaction they write it in.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request, for the log
     * @param evidence the loaded evidence item
     * @param version the version the client sent; a body without it is refused with 422 before this check
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_COMPLIANCE_EVIDENCE_VERSION_OUTDATED} if
     *         the version differs from the stored one
     */
    public void ensureVersion(UUID organizationId, ComplianceEvidence evidence, long version) {
        // Goal: no admin silently overwrites another admin's edit of the same evidence item.
        // A different number means someone saved the evidence item after this client read it, so we refuse with 409.
        if (version != evidence.getVersion()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceEvidenceExceptionLogConstant.VERSION_OUTDATED,
                    evidence.getId(), organizationId, version, evidence.getVersion());
            Map<String, Object> errorValues = new HashMap<>();
            errorValues.put(ComplianceEvidenceConstant.FIELD_EVIDENCE_ID, evidence.getId().toString());
            errorValues.put(ComplianceEvidenceConstant.FIELD_VERSION, evidence.getVersion());
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_EVIDENCE_VERSION_OUTDATED, errorValues);
        }
    }

    /**
     * Purpose:
     * Ensures a member may edit the evidence item: every type but DEVICE_POSTURE.
     *
     * Bigger picture:
     * DEVICE_POSTURE evidence records what Kazan saw when it checked a Mac. An edit could change its words, controls
     * or type and make it certify a fleet that was never checked, so it is refused with 409; the next check records
     * new evidence. It can still be deleted, which leaves the snapshot and the deleted row in place.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId organization of the request, for the log
     * @param evidence the loaded evidence item
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_COMPLIANCE_EVIDENCE_RECORDED_BY_KAZAN} if
     *         the evidence is DEVICE_POSTURE evidence
     */
    public void ensureEditableByMember(UUID organizationId, ComplianceEvidence evidence) {
        // Only evidence a member recorded may be changed by a member.
        if (evidence.getType() == ComplianceEvidenceType.DEVICE_POSTURE) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceEvidenceExceptionLogConstant.EVIDENCE_RECORDED_BY_KAZAN, evidence.getId(),
                    organizationId);
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_EVIDENCE_RECORDED_BY_KAZAN,
                    Map.of(ComplianceEvidenceConstant.FIELD_EVIDENCE_ID, evidence.getId().toString()));
        }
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
        // No evidence has the ID, so the caller gets a not found.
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
        // An open validity, or one that ends on or after the collection, is consistent.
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
     * null, and a FILE item names none. TICKET and DRILL items both name a ticket.
     *
     * Bigger picture:
     * Runs before any source is read, so an item never points at a source its type does not show. The database check
     * enforces the same shape. DEVICE_POSTURE is refused whatever the IDs: only Kazan records it, from its own check
     * of a Mac, so no member can present a device posture that was never checked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-22
     * @param type the evidence type of the request
     * @param pullRequestId the pull request share the request names, or null
     * @param ticketId the ticket the request names, or null
     * @param backupRunId the backup run the request names, or null
     * @throws ValidationException if the source IDs do not match the type
     */
    public void validateSourceMatchesType(ComplianceEvidenceType type, UUID pullRequestId, UUID ticketId,
                                          UUID backupRunId) {
        boolean pullRequestGiven = pullRequestId != null;
        boolean ticketGiven = ticketId != null;
        boolean backupRunGiven = backupRunId != null;
        boolean matches = pullRequestGiven == (type == ComplianceEvidenceType.PULL_REQUEST)
                && ticketGiven == (type == ComplianceEvidenceType.TICKET || type == ComplianceEvidenceType.DRILL)
                && backupRunGiven == (type == ComplianceEvidenceType.BACKUP_RUN)
                && type != ComplianceEvidenceType.DEVICE_POSTURE;
        // Exactly the type's own source is set, so the item can be stored as it is and the database check holds.
        if (matches) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceEvidenceExceptionLogConstant.EVIDENCE_SOURCE_MISMATCH, type, pullRequestId, ticketId,
                backupRunId);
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
        // A share of another organization, or a deleted one, is refused like a missing one.
        if (share.isEmpty()) {
            throw sourceNotFound(ComplianceEvidenceType.PULL_REQUEST, shareId, organizationId);
        }
        return share.get();
    }

    /**
     * Purpose:
     * Ensures the ticket is a live ticket on a board of the organization that the user can see, and no DRILL
     * ticket, and returns it.
     *
     * Bigger picture:
     * Used when a TICKET item is created or updated. A drill is proven by DRILL evidence only, so a drill ticket
     * cited as TICKET is refused and is never counted twice. Evidence shows the ticket's key and title to every member, so an
     * admin may only cite work they could open in Kazan themselves. Visibility is the rule of the ticket API: a
     * member of the ticket's board in any role, whatever the organization role, applied by
     * {@link TicketQueryService#getAccessibleTickets}. An unknown, deleted or foreign ticket and one on a board the
     * user cannot see all answer the same 422, so the answer does not reveal that a hidden ticket exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-09
     * @param userId the user who cites the ticket, whose board memberships decide
     * @param organizationId organization of the request
     * @param ticketId ID of the ticket
     * @return the ticket
     * @throws ValidationException if the organization has no live ticket with the ID on a board the user can see,
     *         or with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_EVIDENCE_TICKET_IS_DRILL} for a DRILL ticket
     */
    public Ticket ensureTicket(UUID userId, UUID organizationId, UUID ticketId) {
        // Read the ticket only when it is live, of the organization and on a board the user is a member of.
        List<Ticket> ticketsTheUserMaySee = ticketQueryService.getAccessibleTickets(userId, organizationId,
                List.of(ticketId));
        // A ticket the user cannot open is refused exactly like a missing one, so its existence does not leak.
        if (ticketsTheUserMaySee.isEmpty()) {
            throw sourceNotFound(ComplianceEvidenceType.TICKET, ticketId, organizationId);
        }
        Ticket ticket = ticketsTheUserMaySee.getFirst();
        // A drill ticket is cited as DRILL evidence, which also checks the control it exercises.
        if (ticket.getType() == TicketType.DRILL) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceEvidenceExceptionLogConstant.EVIDENCE_TICKET_IS_DRILL, ticketId, organizationId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_TICKET_IS_DRILL,
                    Map.of(ComplianceEvidenceConstant.FIELD_TYPE, ComplianceEvidenceType.TICKET,
                            ComplianceEvidenceConstant.FIELD_SOURCE_ID, ticketId));
        }
        return ticket;
    }

    /**
     * Purpose:
     * Ensures the ticket is a live DRILL ticket on a board of the organization that the user can see, and returns
     * it.
     *
     * Bigger picture:
     * Used when a DRILL item is created or updated: drill evidence proves that a drill was run, so it may only cite a
     * drill ticket. Visibility follows {@link #ensureTicket}, since the evidence shows the ticket's key and title to
     * every member. An unknown, deleted, foreign or hidden ticket and a visible ticket of another type all answer the
     * same 422, so the answer does not reveal that a hidden ticket exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param userId the user who cites the ticket, whose board memberships decide
     * @param organizationId organization of the request
     * @param ticketId ID of the ticket
     * @return the drill ticket
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_EVIDENCE_DRILL_TICKET_INVALID}
     *         if the organization has no live DRILL ticket with the ID on a board the user can see
     */
    public Ticket ensureDrillTicket(UUID userId, UUID organizationId, UUID ticketId) {
        // Read the ticket only when it is live, of the organization and on a board the user is a member of.
        List<Ticket> ticketsTheUserMaySee = ticketQueryService.getAccessibleTickets(userId, organizationId,
                List.of(ticketId));
        // A visible DRILL ticket is the only source drill evidence may cite.
        if (!ticketsTheUserMaySee.isEmpty() && ticketsTheUserMaySee.getFirst().getType() == TicketType.DRILL) {
            return ticketsTheUserMaySee.getFirst();
        }

        // A missing or hidden ticket logs no type, so the log tells it apart from a visible ticket of another type.
        TicketType foundType = null;
        if (!ticketsTheUserMaySee.isEmpty()) {
            foundType = ticketsTheUserMaySee.getFirst().getType();
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceEvidenceExceptionLogConstant.EVIDENCE_DRILL_TICKET_INVALID, ticketId, foundType,
                organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_DRILL_TICKET_INVALID,
                Map.of(ComplianceEvidenceConstant.FIELD_TYPE, ComplianceEvidenceType.DRILL,
                        ComplianceEvidenceConstant.FIELD_SOURCE_ID, ticketId));
    }

    /**
     * Purpose:
     * Ensures DRILL evidence lists the control its drill ticket exercises among the controls it proves.
     *
     * Bigger picture:
     * A drill ticket names one control, and the drill evidence citing it is the proof that this control works, so
     * the two may not disagree. The evidence may prove further controls beside it. A drill ticket without a
     * control asks for none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param drillTicket the drill ticket the evidence cites
     * @param controlIds the IDs of the controls the evidence proves after the write, or null for none
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_EVIDENCE_DRILL_CONTROL_MISSING}
     *         naming the drill ticket's control when the list leaves it out
     */
    public void ensureDrillControlListed(Ticket drillTicket, Collection<UUID> controlIds) {
        UUID drillControlId = drillTicket.getControlId();
        // A drill ticket without a control asks the evidence for none.
        if (drillControlId == null) {
            return;
        }
        // The evidence proves the drill's control, and maybe more.
        if (controlIds != null && controlIds.contains(drillControlId)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceEvidenceExceptionLogConstant.EVIDENCE_DRILL_CONTROL_MISSING, drillTicket.getId(),
                drillControlId, controlIds);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_DRILL_CONTROL_MISSING,
                Map.of(ComplianceEvidenceConstant.FIELD_CONTROL_ID, drillControlId));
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
     * inside the read-write transaction of the evidence write. Only a completed run is
     * accepted, because a run in progress or failed proves no backup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-08
     * @param organizationId organization of the request
     * @param runId          ID of the run
     * @return the run, read after its source was locked
     * @throws ValidationException if the organization has no live run with the ID, or its source is deleted
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_BACKUP_RUN_NOT_COMPLETED} if the run is
     *         in progress or failed
     */
    public BackupRun ensureBackupRun(UUID organizationId, UUID runId) {
        Optional<BackupRun> run = backupRunQueryService.findRun(organizationId, runId);
        // A run of another organization, or a deleted one, is refused like a missing one.
        if (run.isEmpty()) {
            throw sourceNotFound(ComplianceEvidenceType.BACKUP_RUN, runId, organizationId);
        }

        // Liveness is read again after the lock: the first read may predate a delete
        // that committed while this request waited for the source row.
        boolean sourceLive = backupRunQueryService.lockLiveSource(organizationId, run.get().getSourceId());
        Optional<BackupRun> liveRun = backupRunQueryService.findRun(organizationId, runId);
        // A source deleted while this request waited for its lock is refused like a missing run.
        if (!sourceLive || liveRun.isEmpty()) {
            throw sourceNotFound(ComplianceEvidenceType.BACKUP_RUN, runId, organizationId);
        }
        // A run in progress or failed proves no backup, so only a completed run is cited.
        if (liveRun.get().getStatus() != BackupRunStatus.COMPLETED) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceEvidenceExceptionLogConstant.EVIDENCE_BACKUP_RUN_NOT_COMPLETED, runId,
                    liveRun.get().getStatus(), organizationId);
            Map<String, Object> errorValues = new HashMap<>();
            errorValues.put(ComplianceEvidenceConstant.FIELD_SOURCE_ID, runId.toString());
            errorValues.put(BackupRunConstant.FIELD_STATUS, liveRun.get().getStatus().name());
            throw new ConflictException(ExceptionDomainKazanError.STA_BACKUP_RUN_NOT_COMPLETED, errorValues);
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
        // No IDs means no links to check, so the query is skipped.
        if (wanted.isEmpty()) {
            return controls;
        }
        controls = controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted);
        // Every distinct ID was found, so all of them are controls of the organization.
        if (controls.size() == wanted.size()) {
            return controls;
        }

        // Goal: the refusal names exactly the IDs that are no control of the organization.
        // Every found ID leaves the wanted set.
        for (ComplianceControl control : controls) {
            // What stays in the wanted set after the loop is unknown to the organization.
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
