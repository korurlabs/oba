package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceFrameworkResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceReadinessResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Maps frameworks and requirements to their responses. Readiness and status are
 * derived by the services and passed in, never stored.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceFrameworkMapper {

    /**
     * Maps a framework and the organization's readiness for it to its response.
     */
    @Mapping(target = "id", source = "framework.id")
    @Mapping(target = "key", source = "framework.key")
    @Mapping(target = "name", source = "framework.name")
    @Mapping(target = "version", source = "framework.version")
    @Mapping(target = "publisher", source = "framework.publisher")
    @Mapping(target = "description", source = "framework.description")
    @Mapping(target = "readiness", source = "readiness")
    ComplianceFrameworkResponse toResponse(ComplianceFramework framework, ComplianceReadinessResponse readiness);

    /**
     * Maps a requirement to the short form a control's links show.
     */
    ComplianceControlRequirementResponse toControlRequirementResponse(ComplianceRequirement requirement);

    /**
     * Maps requirements to the short form, keeping their order.
     */
    List<ComplianceControlRequirementResponse> toControlRequirementResponses(List<ComplianceRequirement> requirements);

    /**
     * Maps a link to the linked control as a requirement row shows it.
     */
    @Mapping(target = "id", source = "controlId")
    @Mapping(target = "key", source = "controlKey")
    @Mapping(target = "name", source = "controlName")
    ComplianceRequirementControlResponse toControlResponse(ComplianceRequirementControlLinkProjection link);

    /**
     * Maps links to the linked controls, keeping their order.
     */
    List<ComplianceRequirementControlResponse> toControlResponses(
            List<ComplianceRequirementControlLinkProjection> links);

    /**
     * Builds one row of the Statement of Applicability. A missing applicability row
     * reads as applicable with no justification; a row whose last decider was
     * deleted leaves the decider fields null.
     *
     * @param requirement   the requirement
     * @param applicability the organization's applicability row, or null
     * @param status        the derived status
     * @param links         the organization's links to the requirement
     * @return the row
     */
    default ComplianceRequirementResponse toRequirementResponse(ComplianceRequirement requirement,
                                                                ComplianceApplicability applicability,
                                                                ComplianceRequirementStatus status,
                                                                List<ComplianceRequirementControlLinkProjection> links) {
        boolean applicable = true;
        String justification = null;
        Instant applicabilityUpdatedAt = null;
        User updatedBy = null;
        if (applicability != null) {
            applicable = applicability.isApplicable();
            justification = applicability.getJustification();
            applicabilityUpdatedAt = applicability.getUpdatedAt();
            updatedBy = applicability.getUpdatedBy();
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

        return new ComplianceRequirementResponse(
                requirement.getId(),
                requirement.getKey(),
                requirement.getFramework().getKey(),
                requirement.getCode(),
                requirement.getTitle(),
                requirement.getDescription(),
                requirement.getGuidance(),
                requirement.getTheme(),
                requirement.getSortOrder(),
                applicable,
                justification,
                applicabilityUpdatedAt,
                updatedById,
                updatedByFirstName,
                updatedByLastName,
                status,
                toControlResponses(links));
    }
}
