package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Maps evidence requests to entities and evidence to their response DTOs.
 *
 * Bigger picture:
 * Organization, number, key, collector and the users are set by the service: the
 * organization comes from the checked request header, number and key from the
 * organization's counter and prefix, never from a body. The service resolves the
 * source IDs to the source entities; that exactly the one matching the type is set
 * is checked by the service and the database. Texts are stored stripped, a blank optional text as null.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceEvidenceMapper {

    /**
     * Purpose:
     * Maps a create request to new evidence without organization, number, key,
     * source, collector or users.
     *
     * Bigger picture:
     * Fills only the fields a client may set; the service resolves the source and adds
     * the rest before the insert, so a body can never point at another organization's
     * pull request, ticket or backup run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param request the {@link ComplianceEvidenceCreateRequest}
     * @return the new, unsaved evidence
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "controls", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "collectedById", ignore = true)
    @Mapping(target = "pullRequestShareId", ignore = true)
    @Mapping(target = "ticketId", ignore = true)
    @Mapping(target = "backupRunId", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "title", source = "title", qualifiedByName = "evidenceStrip")
    @Mapping(target = "description", source = "description", qualifiedByName = "evidenceBlankToNull")
    ComplianceEvidence toEntity(ComplianceEvidenceCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of evidence; the source, the collector and the users are
     * left to the service.
     *
     * Bigger picture:
     * An edit is a full replace of what the client owns, so an absent description
     * clears instead of keeping its old value. Number and key never change. The control
     * IDs of the request are not read here: the service replaces the links from them
     * after this call.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidence the evidence to change in place
     * @param request  the {@link ComplianceEvidenceUpdateRequest}
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "controls", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "collectedById", ignore = true)
    @Mapping(target = "pullRequestShareId", ignore = true)
    @Mapping(target = "ticketId", ignore = true)
    @Mapping(target = "backupRunId", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "title", source = "title", qualifiedByName = "evidenceStrip")
    @Mapping(target = "description", source = "description", qualifiedByName = "evidenceBlankToNull")
    void updateEntity(@MappingTarget ComplianceEvidence evidence, ComplianceEvidenceUpdateRequest request);

    /**
     * Purpose:
     * Builds the {@link ComplianceEvidenceListResponse} of evidence, one row of the
     * evidence register, with its controls. A deleted user leaves its fields null.
     *
     * Bigger picture:
     * Shapes the rows of GET /kazan/compliance/evidence and the shared part of
     * {@link #toDetailResponse}. Shows the source with a few display fields (pull request
     * title, number and repository; ticket key and title; backup run name and completion
     * time), so the register needs no second request, and the controls come from the
     * caller's link query instead of a lazy load per row. The stored IDs are the evidence's own
     * {@link ComplianceEvidence#getPullRequestShareId()}, {@link ComplianceEvidence#getTicketId()},
     * {@link ComplianceEvidence#getBackupRunId()}, {@link ComplianceEvidence#getCollectedById()} and
     * {@link ComplianceEvidence#getUpdatedById()}; the caller resolves the users and sources
     * behind them for a whole list at once, the users through
     * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds},
     * so a list never loads one user or source per row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidence    the evidence
     * @param collectedBy the {@link User} behind the evidence's collectedById, or null when there is none
     * @param updatedBy   the {@link User} behind the evidence's updatedById, or null when there is none
     * @param pullRequestShare the {@link PullRequestShare} behind the evidence's pullRequestShareId, or null
     * @param ticket      the {@link Ticket} behind the evidence's ticketId, or null
     * @param backupRun   the {@link BackupRun} behind the evidence's backupRunId, or null
     * @param controls    the organization's control links of the evidence, by control number
     * @return the list row
     */
    default ComplianceEvidenceListResponse toListResponse(ComplianceEvidence evidence, User collectedBy,
                                                          User updatedBy, PullRequestShare pullRequestShare,
                                                          Ticket ticket, BackupRun backupRun,
                                                          List<ComplianceControlLinkProjection> controls) {
        String pullRequestTitle = null;
        Integer pullRequestNumber = null;
        String pullRequestRepository = null;

        // The register shows the pull request a PULL_REQUEST item cites. Only that type has a share, and a share the
        // caller did not find (deleted since) has nothing to show, so only the stored ID is filled then.
        if (pullRequestShare != null) {
            pullRequestTitle = pullRequestShare.getTitle();
            pullRequestNumber = pullRequestShare.getNumber();
            pullRequestRepository = pullRequestShare.getRepositoryFullName();
        }

        String ticketKey = null;
        String ticketTitle = null;

        // The register shows the ticket a TICKET item cites; a ticket the caller did not find leaves only its ID.
        if (ticket != null) {
            ticketKey = ticket.getKey();
            ticketTitle = ticket.getTitle();
        }

        String backupRunName = null;
        Instant backupRunCompletedAt = null;

        // The register shows the backup run a BACKUP_RUN item cites; a run the caller did not find leaves only its ID.
        if (backupRun != null) {
            backupRunName = backupRun.getExternalName();
            backupRunCompletedAt = backupRun.getCompletedAt();
        }

        List<ComplianceRequirementControlResponse> controlResponses = new ArrayList<>();

        // Goal: an auditor sees which controls the evidence proves.
        // Each link becomes one control summary, in the order the query returned them, which is by control number.
        for (ComplianceControlLinkProjection link : controls) {
            controlResponses.add(new ComplianceRequirementControlResponse(link.getControlId(), link.getControlKey(),
                    link.getControlName(), link.getOutcome()));
        }

        String collectedByFirstName = null;
        String collectedByLastName = null;

        // Fill the collector's name only when there is one to show.
        // Goal: the row shows who collected the evidence. A member without a profile, or one the caller did not
        // find, has no name to show, so only the stored ID is filled.
        if (collectedBy != null && collectedBy.getProfile() != null) {
            collectedByFirstName = collectedBy.getProfile().getFirstName();
            collectedByLastName = collectedBy.getProfile().getLastName();
        }

        String updatedByFirstName = null;
        String updatedByLastName = null;

        // Fill the editor's name only when there is one to show.
        // Goal: the row shows who saved the evidence last. A member without a profile, or one the caller did not
        // find, has no name to show, so only the stored ID is filled.
        if (updatedBy != null && updatedBy.getProfile() != null) {
            updatedByFirstName = updatedBy.getProfile().getFirstName();
            updatedByLastName = updatedBy.getProfile().getLastName();
        }

        return new ComplianceEvidenceListResponse(
                evidence.getId(),
                evidence.getKey(),
                evidence.getNumber(),
                evidence.getTitle(),
                evidence.getDescription(),
                evidence.getType(),
                evidence.getPullRequestShareId(),
                pullRequestTitle,
                pullRequestNumber,
                pullRequestRepository,
                evidence.getTicketId(),
                ticketKey,
                ticketTitle,
                evidence.getBackupRunId(),
                backupRunName,
                backupRunCompletedAt,
                evidence.getCollectedAt(),
                evidence.getCollectedById(),
                collectedByFirstName,
                collectedByLastName,
                evidence.getValidUntil(),
                controlResponses,
                evidence.getUpdatedById(),
                updatedByFirstName,
                updatedByLastName,
                evidence.getCreatedAt(),
                evidence.getUpdatedAt());
    }

    /**
     * Purpose:
     * Builds the {@link ComplianceEvidenceDetailResponse} of evidence: the fields of its
     * list row, the sorted IDs of the controls it proves and the version.
     *
     * Bigger picture:
     * Shapes the single evidence item that GET and PUT /kazan/compliance/evidence/{evidenceId}
     * and POST /kazan/compliance/evidence return. The row part is the item's own
     * {@link #toListResponse} row, so a row and a detail always show the same values. The
     * IDs come from the evidence's own link set through {@link #toControlIds}, so the caller
     * must still be inside the transaction that loaded the evidence. The version is the
     * one the client sends back with its next write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param row      the evidence's {@link ComplianceEvidenceListResponse}, built by {@link #toListResponse}
     * @param evidence the same evidence, with its control set still loadable
     * @return the detail response
     */
    default ComplianceEvidenceDetailResponse toDetailResponse(ComplianceEvidenceListResponse row,
                                                              ComplianceEvidence evidence) {
        return new ComplianceEvidenceDetailResponse(
                row.id(),
                row.key(),
                row.number(),
                row.title(),
                row.description(),
                row.type(),
                row.pullRequestId(),
                row.pullRequestTitle(),
                row.pullRequestNumber(),
                row.pullRequestRepository(),
                row.ticketId(),
                row.ticketKey(),
                row.ticketTitle(),
                row.backupRunId(),
                row.backupRunName(),
                row.backupRunCompletedAt(),
                row.collectedAt(),
                row.collectedById(),
                row.collectedByFirstName(),
                row.collectedByLastName(),
                row.validUntil(),
                row.controls(),
                row.updatedById(),
                row.updatedByFirstName(),
                row.updatedByLastName(),
                row.createdAt(),
                toControlIds(evidence.getControls()),
                evidence.getVersion(),
                row.updatedAt());
    }

    /**
     * Purpose:
     * Turns the controls an evidence item proves into their IDs, sorted by their text form.
     *
     * Bigger picture:
     * Fills {@link ComplianceEvidenceDetailResponse#controlIds()}, the list an edit screen
     * sends back as {@link ComplianceEvidenceUpdateRequest#controlIds()}. The text order is
     * the order PostgreSQL gives UUIDs, the same order
     * {@link ComplianceControlMapper#toRequirementIds} uses. A missing set reads as no
     * links, so the answer is never null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param controls the controls the evidence proves; may be null
     * @return the control IDs, sorted; empty when there are none
     */
    @Named("evidenceControlIds")
    default List<UUID> toControlIds(Set<ComplianceControl> controls) {
        // 1. Answer an empty list when there is no link set
        // Goal: clients always get a list they can send back. Evidence built without its control set proves no
        // control, so we answer an empty list instead of null.
        if (controls == null) {
            return new ArrayList<>();
        }

        // 2. Sort the IDs by their text form
        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare. We file each linked control's ID under its text, and
        // the tree map keeps the texts sorted.
        for (ComplianceControl control : controls) {
            sorted.put(control.getId().toString(), control.getId());
        }
        return new ArrayList<>(sorted.values());
    }

    /**
     * Purpose:
     * Strips a required text before it is stored; validation already refused a blank one.
     *
     * Bigger picture:
     * Keeps stray spaces out of evidence titles, so search and display match what the
     * user meant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param value the text from the request
     * @return the stripped text, or null when none was given
     */
    @Named("evidenceStrip")
    default String strip(String value) {
        // A missing text stays missing; there is nothing to strip.
        if (value == null) {
            return null;
        }
        return value.strip();
    }

    /**
     * Purpose:
     * Stores a blank optional text as null and strips any other.
     *
     * Bigger picture:
     * One empty state per optional field, so a cleared text and a missing text read
     * the same everywhere.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param value the optional text from the request
     * @return the stripped text, or null when it is blank
     */
    @Named("evidenceBlankToNull")
    default String blankToNull(String value) {
        // A missing or blank text is stored as null, so an optional field has one empty state.
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
