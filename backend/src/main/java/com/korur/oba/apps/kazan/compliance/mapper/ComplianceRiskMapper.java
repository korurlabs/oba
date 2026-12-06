package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskVulnerabilityResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Maps risk requests to entities and risks to their response DTOs.
 *
 * Organization, number, key and the users are set by the service, and the score is
 * computed by the database, never taken from a body. The assets of a request are
 * written as links by the service. Texts are stored stripped, a blank optional text
 * as null. The level of the score and the controls of the risk are derived on every
 * read.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceRiskMapper {

    /**
     * Maps a create request to a new risk without organization, number, key, score or
     * users.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "assets", ignore = true)
    @Mapping(target = "requirements", ignore = true)
    @Mapping(target = "vulnerabilities", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "score", ignore = true)
    @Mapping(target = "title", source = "title", qualifiedByName = "riskStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "riskStrip")
    @Mapping(target = "category", source = "category", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "treatmentPlan", source = "treatmentPlan", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "approvedBy", source = "approvedBy", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "acceptanceJustification", source = "acceptanceJustification",
            qualifiedByName = "riskBlankToNull")
    ComplianceRisk toEntity(ComplianceRiskRequest request);

    /**
     * Replaces the fields of a risk. A null optional field clears it.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "assets", ignore = true)
    @Mapping(target = "requirements", ignore = true)
    @Mapping(target = "vulnerabilities", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "score", ignore = true)
    @Mapping(target = "title", source = "title", qualifiedByName = "riskStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "riskStrip")
    @Mapping(target = "category", source = "category", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "treatmentPlan", source = "treatmentPlan", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "approvedBy", source = "approvedBy", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "acceptanceJustification", source = "acceptanceJustification",
            qualifiedByName = "riskBlankToNull")
    void updateEntity(@MappingTarget ComplianceRisk risk, ComplianceRiskRequest request);

    /**
     * Builds the response of a risk with its links and its derived controls. The level
     * and the asset criticalities come from the caller, which holds the calculators. A
     * deleted editor leaves the editor fields null.
     *
     * @param risk               the risk
     * @param level              the level of the risk's score
     * @param assets             the risk's assets with their criticality, by asset number
     * @param requirementLinks   the risk's requirement links, in framework and document order
     * @param controlLinks       the organization's control links of the risk's requirements, by control number
     * @param vulnerabilityLinks the risk's links to live vulnerabilities, by vulnerability number
     * @return the response
     */
    default ComplianceRiskResponse toResponse(ComplianceRisk risk, ComplianceRiskLevel level,
                                              List<ComplianceAssetSummaryResponse> assets,
                                              List<ComplianceRiskRequirementLinkProjection> requirementLinks,
                                              List<ComplianceRequirementControlLinkProjection> controlLinks,
                                              List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks) {
        User updatedBy = risk.getUpdatedBy();
        List<ComplianceControlRequirementResponse> requirements = new ArrayList<>();
        Set<UUID> requirementIds = new HashSet<>();
        for (ComplianceRiskRequirementLinkProjection link : requirementLinks) {
            requirements.add(new ComplianceControlRequirementResponse(link.getRequirementId(), link.getRequirementKey(),
                    link.getCode(), link.getTitle()));
            requirementIds.add(link.getRequirementId());
        }

        List<ComplianceRiskVulnerabilityResponse> vulnerabilities = new ArrayList<>();
        for (ComplianceRiskVulnerabilityLinkProjection link : vulnerabilityLinks) {
            vulnerabilities.add(new ComplianceRiskVulnerabilityResponse(link.getVulnerabilityId(),
                    link.getVulnerabilityKey(), link.getVulnerabilityTitle(),
                    VulnerabilitySeverity.fromScore(link.getImpactScore()), link.getStatus()));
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

        return new ComplianceRiskResponse(
                risk.getId(),
                risk.getKey(),
                risk.getNumber(),
                risk.getTitle(),
                risk.getCategory(),
                risk.getDescription(),
                risk.getOwnerRole(),
                risk.getLikelihood(),
                risk.getImpact(),
                risk.getScore(),
                level,
                risk.getTreatment(),
                risk.getTreatmentPlan(),
                risk.getResidualLevel(),
                risk.getStatus(),
                risk.getApproval(),
                risk.getApprovedOn(),
                risk.getApprovedBy(),
                risk.getAcceptanceJustification(),
                assets,
                requirements,
                deriveControls(requirementIds, controlLinks),
                vulnerabilities,
                updatedById,
                updatedByFirstName,
                updatedByLastName,
                risk.getCreatedAt(),
                risk.getUpdatedAt());
    }

    /**
     * The controls of a risk: the distinct controls linked to any of its
     * requirements, in the order of the links, which is by control number.
     *
     * @param requirementIds the IDs of the risk's requirements
     * @param controlLinks   control links of requirements, by control number; links of other requirements are skipped
     * @return the distinct controls
     */
    default List<ComplianceRequirementControlResponse> deriveControls(Set<UUID> requirementIds,
                                                                     List<ComplianceRequirementControlLinkProjection> controlLinks) {
        List<ComplianceRequirementControlResponse> controls = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (ComplianceRequirementControlLinkProjection link : controlLinks) {
            if (requirementIds.contains(link.getRequirementId()) && seen.add(link.getControlId())) {
                controls.add(new ComplianceRequirementControlResponse(link.getControlId(), link.getControlKey(),
                        link.getControlName(), link.getOutcome()));
            }
        }
        return controls;
    }

    /**
     * Strips a required text before it is stored; validation already refused a blank one.
     */
    /**
     * Maps the risk side of a vulnerability link to the summary the vulnerability
     * response lists.
     */
    default ComplianceRiskSummaryResponse toSummaryResponse(ComplianceRiskVulnerabilityLinkProjection link,
                                                            ComplianceRiskLevel level) {
        return new ComplianceRiskSummaryResponse(link.getRiskId(), link.getRiskKey(), link.getRiskTitle(), level);
    }

    @Named("riskStrip")
    default String strip(String value) {
        if (value == null) {
            return null;
        }
        return value.strip();
    }

    /**
     * Stores a blank optional text as null and strips any other.
     */
    @Named("riskBlankToNull")
    default String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
