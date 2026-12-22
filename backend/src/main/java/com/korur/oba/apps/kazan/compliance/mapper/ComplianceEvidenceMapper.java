package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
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
 * is checked by the service and the database. Texts are copied as sent: stripping them,
 * and storing a blank optional text as null, is input normalisation the command service
 * does, not a field copy. The sorted control IDs of the detail are derived by the caller
 * and passed in.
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
    @Mapping(target = "devicePostureSnapshotId", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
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
    @Mapping(target = "devicePostureSnapshotId", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
    void updateEntity(@MappingTarget ComplianceEvidence evidence, ComplianceEvidenceUpdateRequest request);

    /**
     * Purpose:
     * Maps evidence, its users, its source and its control links to its
     * {@link ComplianceEvidenceListResponse}, one row of the evidence register. A missing user,
     * profile or source leaves its display fields null.
     *
     * Bigger picture:
     * Shapes the rows of GET /kazan/compliance/evidence. Shows the source with a few display
     * fields (pull request title, number and repository; ticket key and title; backup run
     * name and completion time), so the register needs no second request, and the controls
     * come from the caller's link query through {@link #toControlResponses} instead of a lazy
     * load per row. The stored IDs are the evidence's own
     * {@link ComplianceEvidence#getPullRequestShareId()}, {@link ComplianceEvidence#getTicketId()},
     * {@link ComplianceEvidence#getBackupRunId()}, {@link ComplianceEvidence#getCollectedById()} and
     * {@link ComplianceEvidence#getUpdatedById()}; the caller resolves the users and sources
     * behind them for a whole list at once, the users through
     * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds},
     * so a list never loads one user or source per row. The display fields are null-safe
     * nested reads: MapStruct leaves them null when the user, profile or source is missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param evidence         the evidence
     * @param collectedBy      the {@link User} behind the evidence's collectedById, or null when there is none
     * @param updatedBy        the {@link User} behind the evidence's updatedById, or null when there is none
     * @param pullRequestShare the {@link PullRequestShare} behind the evidence's pullRequestShareId, or null
     * @param ticket           the {@link Ticket} behind the evidence's ticketId, or null
     * @param backupRun        the {@link BackupRun} behind the evidence's backupRunId, or null
     * @param controls         the organization's control links of the evidence, by control number
     * @return the list row
     */
    @Mapping(target = "id", source = "evidence.id")
    @Mapping(target = "key", source = "evidence.key")
    @Mapping(target = "number", source = "evidence.number")
    @Mapping(target = "title", source = "evidence.title")
    @Mapping(target = "description", source = "evidence.description")
    @Mapping(target = "type", source = "evidence.type")
    @Mapping(target = "pullRequestId", source = "evidence.pullRequestShareId")
    @Mapping(target = "pullRequestTitle", source = "pullRequestShare.title")
    @Mapping(target = "pullRequestNumber", source = "pullRequestShare.number")
    @Mapping(target = "pullRequestRepository", source = "pullRequestShare.repositoryFullName")
    @Mapping(target = "ticketId", source = "evidence.ticketId")
    @Mapping(target = "ticketKey", source = "ticket.key")
    @Mapping(target = "ticketTitle", source = "ticket.title")
    @Mapping(target = "backupRunId", source = "evidence.backupRunId")
    @Mapping(target = "backupRunName", source = "backupRun.externalName")
    @Mapping(target = "backupRunCompletedAt", source = "backupRun.finishedAt")
    @Mapping(target = "collectedAt", source = "evidence.collectedAt")
    @Mapping(target = "collectedById", source = "evidence.collectedById")
    @Mapping(target = "collectedByFirstName", source = "collectedBy.profile.firstName")
    @Mapping(target = "collectedByLastName", source = "collectedBy.profile.lastName")
    @Mapping(target = "validUntil", source = "evidence.validUntil")
    @Mapping(target = "controls", source = "controls")
    @Mapping(target = "updatedById", source = "evidence.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "evidence.createdAt")
    @Mapping(target = "updatedAt", source = "evidence.updatedAt")
    ComplianceEvidenceListResponse toListResponse(ComplianceEvidence evidence, User collectedBy, User updatedBy,
                                                  PullRequestShare pullRequestShare, Ticket ticket,
                                                  BackupRun backupRun,
                                                  List<ComplianceControlLinkProjection> controls);

    /**
     * Purpose:
     * Maps evidence, its users, its source, its control links and the sorted IDs of the
     * controls it proves to its {@link ComplianceEvidenceDetailResponse}, with its version.
     *
     * Bigger picture:
     * Shapes the single evidence item that GET and PUT /kazan/compliance/evidence/{evidenceId}
     * and POST /kazan/compliance/evidence return. It copies the same sources as
     * {@link #toListResponse}, so a row and a detail always show the same values. The
     * caller reads the IDs from the evidence's own link set and sorts them by their text
     * form, since the order is a promise of the API. The version is the one the client
     * sends back with its next write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param evidence         the evidence
     * @param collectedBy      the {@link User} behind the evidence's collectedById, or null when there is none
     * @param updatedBy        the {@link User} behind the evidence's updatedById, or null when there is none
     * @param pullRequestShare the {@link PullRequestShare} behind the evidence's pullRequestShareId, or null
     * @param ticket           the {@link Ticket} behind the evidence's ticketId, or null
     * @param backupRun        the {@link BackupRun} behind the evidence's backupRunId, or null
     * @param controls         the organization's control links of the evidence, by control number
     * @param controlIds       the IDs of the controls the evidence proves, sorted, never null
     * @return the detail response
     */
    @Mapping(target = "id", source = "evidence.id")
    @Mapping(target = "key", source = "evidence.key")
    @Mapping(target = "number", source = "evidence.number")
    @Mapping(target = "title", source = "evidence.title")
    @Mapping(target = "description", source = "evidence.description")
    @Mapping(target = "type", source = "evidence.type")
    @Mapping(target = "pullRequestId", source = "evidence.pullRequestShareId")
    @Mapping(target = "pullRequestTitle", source = "pullRequestShare.title")
    @Mapping(target = "pullRequestNumber", source = "pullRequestShare.number")
    @Mapping(target = "pullRequestRepository", source = "pullRequestShare.repositoryFullName")
    @Mapping(target = "ticketId", source = "evidence.ticketId")
    @Mapping(target = "ticketKey", source = "ticket.key")
    @Mapping(target = "ticketTitle", source = "ticket.title")
    @Mapping(target = "backupRunId", source = "evidence.backupRunId")
    @Mapping(target = "backupRunName", source = "backupRun.externalName")
    @Mapping(target = "backupRunCompletedAt", source = "backupRun.finishedAt")
    @Mapping(target = "collectedAt", source = "evidence.collectedAt")
    @Mapping(target = "collectedById", source = "evidence.collectedById")
    @Mapping(target = "collectedByFirstName", source = "collectedBy.profile.firstName")
    @Mapping(target = "collectedByLastName", source = "collectedBy.profile.lastName")
    @Mapping(target = "validUntil", source = "evidence.validUntil")
    @Mapping(target = "controls", source = "controls")
    @Mapping(target = "updatedById", source = "evidence.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "evidence.createdAt")
    @Mapping(target = "updatedAt", source = "evidence.updatedAt")
    @Mapping(target = "controlIds", source = "controlIds")
    @Mapping(target = "version", source = "evidence.version")
    ComplianceEvidenceDetailResponse toDetailResponse(ComplianceEvidence evidence, User collectedBy, User updatedBy,
                                                      PullRequestShare pullRequestShare, Ticket ticket,
                                                      BackupRun backupRun,
                                                      List<ComplianceControlLinkProjection> controls,
                                                      List<UUID> controlIds);

    /**
     * Purpose:
     * Maps a control link to the control as the evidence shows it.
     *
     * Bigger picture:
     * Shows an auditor a control the evidence proves, without loading the control entity.
     * {@link #toControlResponses} calls it for each link.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link the link
     * @return the control summary
     */
    @Mapping(target = "id", source = "controlId")
    @Mapping(target = "key", source = "controlKey")
    @Mapping(target = "name", source = "controlName")
    @Mapping(target = "outcome", source = "outcome")
    ComplianceRequirementControlResponse toControlResponse(ComplianceControlLinkProjection link);

    /**
     * Purpose:
     * Maps control links to the controls the evidence proves, keeping their order.
     *
     * Bigger picture:
     * Keeps the control number order the link query returned. MapStruct calls
     * {@link #toControlResponse} for each link, and {@link #toListResponse} and
     * {@link #toDetailResponse} use it for their controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param links the links, by control number
     * @return the controls, in the same order
     */
    List<ComplianceRequirementControlResponse> toControlResponses(List<ComplianceControlLinkProjection> links);
}
