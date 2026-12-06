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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Maps evidence requests to entities and evidence to their response DTOs.
 *
 * Organization, number, key, collector and the users are set by the service: the
 * organization comes from the checked request header, number and key from the
 * organization's counter and prefix, never from a body. The service resolves the
 * source IDs to the source entities; that exactly the one matching the type is set
 * is checked by the service and the database. Texts are stored stripped, a blank optional text as null.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceEvidenceMapper {

    /**
     * Maps a create request to new evidence without organization, number, key,
     * source, collector or users.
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
    @Mapping(target = "title", source = "title", qualifiedByName = "evidenceStrip")
    @Mapping(target = "description", source = "description", qualifiedByName = "evidenceBlankToNull")
    ComplianceEvidence toEntity(ComplianceEvidenceRequest request);

    /**
     * Replaces the fields of evidence; the source, the collector and the users are
     * left to the service.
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
    @Mapping(target = "title", source = "title", qualifiedByName = "evidenceStrip")
    @Mapping(target = "description", source = "description", qualifiedByName = "evidenceBlankToNull")
    void updateEntity(@MappingTarget ComplianceEvidence evidence, ComplianceEvidenceRequest request);

    /**
     * Builds the response of evidence with its controls. A deleted user leaves its
     * fields null.
     *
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
        if (evidence.getPullRequest() != null) {
            pullRequestId = evidence.getPullRequest().getId();
            pullRequestTitle = evidence.getPullRequest().getTitle();
            pullRequestNumber = evidence.getPullRequest().getNumber();
            pullRequestRepository = evidence.getPullRequest().getRepositoryFullName();
        }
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
        if (evidence.getBackupRun() != null) {
            backupRunId = evidence.getBackupRun().getId();
            backupRunName = evidence.getBackupRun().getExternalName();
            backupRunCompletedAt = evidence.getBackupRun().getCompletedAt();
        }
        List<ComplianceRequirementControlResponse> controlResponses = new ArrayList<>();
        for (ComplianceControlLinkProjection link : controls) {
            controlResponses.add(new ComplianceRequirementControlResponse(link.getControlId(), link.getControlKey(),
                    link.getControlName(), link.getOutcome()));
        }

        UUID collectedById = null;
        String collectedByFirstName = null;
        String collectedByLastName = null;
        if (collectedBy != null) {
            collectedById = collectedBy.getId();
            if (collectedBy.getProfile() != null) {
                collectedByFirstName = collectedBy.getProfile().getFirstName();
                collectedByLastName = collectedBy.getProfile().getLastName();
            }
        }

        UUID updatedById = null;
        String updatedByFirstName = null;
        String updatedByLastName = null;
        if (updatedBy != null) {
            updatedById = updatedBy.getId();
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
                evidence.getUpdatedAt());
    }

    /**
     * Strips a required text before it is stored; validation already refused a blank one.
     */
    @Named("evidenceStrip")
    default String strip(String value) {
        if (value == null) {
            return null;
        }
        return value.strip();
    }

    /**
     * Stores a blank optional text as null and strips any other.
     */
    @Named("evidenceBlankToNull")
    default String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
