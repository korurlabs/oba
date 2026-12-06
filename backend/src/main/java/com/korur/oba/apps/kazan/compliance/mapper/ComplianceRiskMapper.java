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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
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
 * Purpose:
 * Maps risk requests to entities and risks to their response DTOs.
 *
 * Bigger picture:
 * Organization, number, key and the users are set by the service, and the score is
 * computed by the database, never taken from a body. The assets of a create request,
 * and the asset, requirement and vulnerability sets of an update request, are written
 * as links by the service, never by this mapper. The
 * version is never mapped from a request: Hibernate counts it, and the response
 * returns it for the client's next write. Texts are stored stripped, a blank optional text
 * as null. The level of the score and the controls of the risk are derived on every
 * read, so a changed control link shows on the risk at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceRiskMapper {

    /**
     * Purpose:
     * Maps a create request to a new risk without organization, number, key, score or
     * users.
     *
     * Bigger picture:
     * Fills only the fields a client may set; links are written by the service, and the
     * score is a generated column, so a body can never set a score that disagrees with
     * its likelihood and impact. The version starts at 0 and is Hibernate's to count.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param request the create request
     * @return the new, unsaved risk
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
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "score", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "title", source = "title", qualifiedByName = "riskStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "riskStrip")
    @Mapping(target = "category", source = "category", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "treatmentPlan", source = "treatmentPlan", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "approvedBy", source = "approvedBy", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "acceptanceJustification", source = "acceptanceJustification",
            qualifiedByName = "riskBlankToNull")
    ComplianceRisk toEntity(ComplianceRiskCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of a risk. A null optional field clears it.
     *
     * Bigger picture:
     * An edit is a full replace of what the client owns, so a risk register entry
     * always shows the last submitted assessment. Number and key never change, and the
     * ID lists of the {@link ComplianceRiskUpdateRequest} are not read here: the
     * service replaces the links from them after this call. The version in the request is only compared with the stored one by the
     * service and never copied, since Hibernate alone bumps it on flush.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk    the risk to change in place
     * @param request the update request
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
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "score", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "title", source = "title", qualifiedByName = "riskStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "riskStrip")
    @Mapping(target = "category", source = "category", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "treatmentPlan", source = "treatmentPlan", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "approvedBy", source = "approvedBy", qualifiedByName = "riskBlankToNull")
    @Mapping(target = "acceptanceJustification", source = "acceptanceJustification",
            qualifiedByName = "riskBlankToNull")
    void updateEntity(@MappingTarget ComplianceRisk risk, ComplianceRiskUpdateRequest request);

    /**
     * Builds the response of a risk with its links and its derived controls.
     *
     * Step 1 - Map the requirements:
     * Each requirement link becomes a requirement summary, and its ID is kept to tell
     * which control links belong to this risk.
     *
     * Step 2 - Map the vulnerabilities:
     * Each link to a live vulnerability becomes a summary whose severity is derived
     * from the impact score, the same way the vulnerability register derives it.
     *
     * Step 3 - Resolve the editor:
     * The editor's id is the risk's own {@link ComplianceRisk#getUpdatedById()}; its
     * name comes from the {@link User} the caller resolved, for a whole page at once,
     * through
     * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds}.
     * A deleted editor leaves the editor fields null instead of failing the read.
     *
     * Step 4 - Build the response:
     * The level and the asset criticalities come from the caller, which holds the
     * calculators; the controls are derived from the requirement IDs of step 1.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk               the risk
     * @param updatedBy          the {@link User} behind the risk's updatedById, or null when there is none
     * @param level              the level of the risk's score
     * @param assets             the risk's assets with their criticality, by asset number
     * @param requirementLinks   the risk's requirement links, in framework and document order
     * @param controlLinks       the organization's control links of the risk's requirements, by control number
     * @param vulnerabilityLinks the risk's links to live vulnerabilities, by vulnerability number
     * @return the response
     */
    default ComplianceRiskResponse toResponse(ComplianceRisk risk, User updatedBy, ComplianceRiskLevel level,
                                              List<ComplianceAssetSummaryResponse> assets,
                                              List<ComplianceRiskRequirementLinkProjection> requirementLinks,
                                              List<ComplianceRequirementControlLinkProjection> controlLinks,
                                              List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks) {

        // 1. Map the requirements
        List<ComplianceControlRequirementResponse> requirements = new ArrayList<>();
        Set<UUID> requirementIds = new HashSet<>();

        // Goal: the risk detail lists the requirements it relates to and shows the controls that treat it.
        // Each link becomes a summary in the response, and its requirement ID is kept so step 4 can pick the
        // control links that belong to this risk.
        for (ComplianceRiskRequirementLinkProjection link : requirementLinks) {
            requirements.add(new ComplianceControlRequirementResponse(link.getRequirementId(), link.getRequirementKey(),
                    link.getCode(), link.getTitle()));
            requirementIds.add(link.getRequirementId());
        }

        // 2. Map the vulnerabilities
        List<ComplianceRiskVulnerabilityResponse> vulnerabilities = new ArrayList<>();

        // Goal: the risk detail shows which known vulnerabilities make the risk more likely.
        // Each link becomes a summary whose severity is derived from the impact score, so it matches the
        // severity the vulnerability register shows.
        for (ComplianceRiskVulnerabilityLinkProjection link : vulnerabilityLinks) {
            vulnerabilities.add(new ComplianceRiskVulnerabilityResponse(link.getVulnerabilityId(),
                    link.getVulnerabilityKey(), link.getVulnerabilityTitle(),
                    VulnerabilitySeverity.fromScore(link.getImpactScore()), link.getStatus()));
        }

        // 3. Resolve the editor
        String updatedByFirstName = null;
        String updatedByLastName = null;

        // The detail shows who saved the risk last. A member without a profile, or one the caller did not find,
        // has no name to show, so only the stored ID is filled.
        if (updatedBy != null && updatedBy.getProfile() != null) {
            updatedByFirstName = updatedBy.getProfile().getFirstName();
            updatedByLastName = updatedBy.getProfile().getLastName();
        }

        // 4. Build the response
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
                risk.getUpdatedById(),
                updatedByFirstName,
                updatedByLastName,
                risk.getCreatedAt(),
                risk.getVersion(),
                risk.getUpdatedAt());
    }

    /**
     * Purpose:
     * The controls of a risk: the distinct controls linked to any of its
     * requirements, in the order of the links, which is by control number.
     *
     * Bigger picture:
     * A risk is treated by the controls that meet its requirements, so the controls
     * are derived, never stored on the risk. One control that meets two of the
     * requirements is shown once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requirementIds the IDs of the risk's requirements
     * @param controlLinks   control links of requirements, by control number; links of other requirements are skipped
     * @return the distinct controls
     */
    default List<ComplianceRequirementControlResponse> deriveControls(Set<UUID> requirementIds,
                                                                     List<ComplianceRequirementControlLinkProjection> controlLinks) {
        List<ComplianceRequirementControlResponse> controls = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();

        // Goal: the risk detail shows the controls that treat the risk through its requirements.
        // The links arrive by control number; seen remembers the controls already added.
        for (ComplianceRequirementControlLinkProjection link : controlLinks) {
            // Keep a link only when it belongs to one of the risk's requirements and its control is new,
            // so a control that meets two of the requirements is listed once.
            if (requirementIds.contains(link.getRequirementId()) && seen.add(link.getControlId())) {
                controls.add(new ComplianceRequirementControlResponse(link.getControlId(), link.getControlKey(),
                        link.getControlName(), link.getOutcome()));
            }
        }
        return controls;
    }

    /**
     * Purpose:
     * Maps the risk side of a vulnerability link to the summary the vulnerability
     * response lists.
     *
     * Bigger picture:
     * The vulnerability detail shows its risks from the link projection, so no risk
     * entity is loaded per link. The level is passed in because the caller already
     * computed it from the risk score with the level calculator.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link  the vulnerability link with the risk's key, title and score
     * @param level the level of the risk score
     * @return the risk summary
     */
    default ComplianceRiskSummaryResponse toSummaryResponse(ComplianceRiskVulnerabilityLinkProjection link,
                                                            ComplianceRiskLevel level) {
        return new ComplianceRiskSummaryResponse(link.getRiskId(), link.getRiskKey(), link.getRiskTitle(), level);
    }

    /**
     * Purpose:
     * Strips a required text before it is stored; validation already refused a blank one.
     *
     * Bigger picture:
     * Keeps stray spaces out of risk titles and owner roles, so search and display
     * match what the user meant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param value the text from the request
     * @return the stripped text, or null when none was given
     */
    @Named("riskStrip")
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
    @Named("riskBlankToNull")
    default String blankToNull(String value) {
        // A missing or blank text is stored as null, so an optional field has one empty state.
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
