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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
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
     * @param request the create request
     * @return the new, unsaved evidence
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "controls", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "collectedBy", ignore = true)
    @Mapping(target = "pullRequest", ignore = true)
    @Mapping(target = "ticket", ignore = true)
    @Mapping(target = "backupRun", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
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
     * clears instead of keeping its old value. Number and key never change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidence the evidence to change in place
     * @param request  the update request
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "controls", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "collectedBy", ignore = true)
    @Mapping(target = "pullRequest", ignore = true)
    @Mapping(target = "ticket", ignore = true)
    @Mapping(target = "backupRun", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "title", source = "title", qualifiedByName = "evidenceStrip")
    @Mapping(target = "description", source = "description", qualifiedByName = "evidenceBlankToNull")
    void updateEntity(@MappingTarget ComplianceEvidence evidence, ComplianceEvidenceUpdateRequest request);

    /**
     * Purpose:
     * Builds the response of evidence with its controls. A deleted user leaves its
     * fields null.
     *
     * Bigger picture:
     * Exposes only the ID of the source, so the evidence register links to the pull
     * request, ticket or backup run without copying their data, and the controls come
     * from the caller's link query instead of a lazy load per row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidence    the evidence
     * @param controls    the organization's control links of the evidence, by control number
     * @return the response
     */
    default ComplianceEvidenceResponse toResponse(ComplianceEvidence evidence,
                                                  List<ComplianceControlLinkProjection> controls) {
        User collectedBy = evidence.getCollectedBy();
        User updatedBy = evidence.getUpdatedBy();
        UUID pullRequestId = null;
        String pullRequestTitle = null;
        Integer pullRequestNumber = null;
        String pullRequestRepository = null;

        // Only the type's own source is set; the other two stay null, so each is read only when present.
        if (evidence.getPullRequest() != null) {
            pullRequestId = evidence.getPullRequest().getId();
            pullRequestTitle = evidence.getPullRequest().getTitle();
            pullRequestNumber = evidence.getPullRequest().getNumber();
            pullRequestRepository = evidence.getPullRequest().getRepositoryFullName();
        }

        // Set only for TICKET evidence.
        UUID ticketId = null;
        String ticketKey = null;
        String ticketTitle = null;
        if (evidence.getTicket() != null) {
            ticketId = evidence.getTicket().getId();
            ticketKey = evidence.getTicket().getKey();
            ticketTitle = evidence.getTicket().getTitle();
        }
        UUID backupRunId = null;
        String backupRunName = null;
        Instant backupRunCompletedAt = null;

        // Set only for BACKUP_RUN evidence.
        if (evidence.getBackupRun() != null) {
            backupRunId = evidence.getBackupRun().getId();
            backupRunName = evidence.getBackupRun().getExternalName();
            backupRunCompletedAt = evidence.getBackupRun().getCompletedAt();
        }
        List<ComplianceRequirementControlResponse> controlResponses = new ArrayList<>();

        // Goal: an auditor sees which controls the evidence proves.
        // Each link becomes one control summary, in the order the query returned them, which is by control number.
        for (ComplianceControlLinkProjection link : controls) {
            controlResponses.add(new ComplianceRequirementControlResponse(link.getControlId(), link.getControlKey(),
                    link.getControlName(), link.getOutcome()));
        }

        UUID collectedById = null;
        String collectedByFirstName = null;
        String collectedByLastName = null;

        // The detail shows who collected the evidence. The member can be deleted; the fields stay empty then.
        if (collectedBy != null) {
            collectedById = collectedBy.getId();

            // A member without a profile has no name to show, so only the ID is filled.
            if (collectedBy.getProfile() != null) {
                collectedByFirstName = collectedBy.getProfile().getFirstName();
                collectedByLastName = collectedBy.getProfile().getLastName();
            }
        }

        UUID updatedById = null;
        String updatedByFirstName = null;
        String updatedByLastName = null;

        // The detail shows who saved the evidence last. The member can be deleted; the fields stay empty then.
        if (updatedBy != null) {
            updatedById = updatedBy.getId();

            // A member without a profile has no name to show, so only the ID is filled.
            if (updatedBy.getProfile() != null) {
                updatedByFirstName = updatedBy.getProfile().getFirstName();
                updatedByLastName = updatedBy.getProfile().getLastName();
            }
        }

        return new ComplianceEvidenceResponse(
                evidence.getId(),
                evidence.getKey(),
                evidence.getNumber(),
                evidence.getTitle(),
                evidence.getDescription(),
                evidence.getType(),
                pullRequestId,
                pullRequestTitle,
                pullRequestNumber,
                pullRequestRepository,
                ticketId,
                ticketKey,
                ticketTitle,
                backupRunId,
                backupRunName,
                backupRunCompletedAt,
                evidence.getCollectedAt(),
                collectedById,
                collectedByFirstName,
                collectedByLastName,
                evidence.getValidUntil(),
                controlResponses,
                updatedById,
                updatedByFirstName,
                updatedByLastName,
                evidence.getCreatedAt(),
                evidence.getVersion(),
                evidence.getUpdatedAt());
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
