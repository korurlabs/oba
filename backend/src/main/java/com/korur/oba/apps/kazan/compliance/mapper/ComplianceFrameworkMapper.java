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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceFrameworkListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceReadinessResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Maps frameworks ({@link ComplianceFramework}), requirements
 * ({@link ComplianceRequirement}) and control links
 * ({@link ComplianceRequirementControlLinkProjection}) to their responses.
 *
 * Bigger picture:
 * Readiness and status are derived by
 * {@link com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculator} in the
 * services ({@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceFrameworkQueryServiceImpl},
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl}) and passed in,
 * never stored, so the mapper only shapes data and holds no rule.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceFrameworkMapper {

    /**
     * Purpose:
     * Maps a framework and the organization's {@link ComplianceReadinessResponse} for it
     * to its {@link ComplianceFrameworkListResponse}.
     *
     * Bigger picture:
     * Shapes each card of the framework list, GET /kazan/compliance/frameworks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param framework the framework
     * @param readiness the organization's readiness, computed over all requirements
     * @return the response
     */
    @Mapping(target = "id", source = "framework.id")
    @Mapping(target = "key", source = "framework.key")
    @Mapping(target = "name", source = "framework.name")
    @Mapping(target = "version", source = "framework.version")
    @Mapping(target = "publisher", source = "framework.publisher")
    @Mapping(target = "description", source = "framework.description")
    @Mapping(target = "readiness", source = "readiness")
    ComplianceFrameworkListResponse toListResponse(ComplianceFramework framework,
                                                   ComplianceReadinessResponse readiness);

    /**
     * Purpose:
     * Maps a link to the linked control as a requirement row shows it, a
     * {@link ComplianceRequirementControlResponse}.
     *
     * Bigger picture:
     * Shows in each Statement of Applicability row which controls implement it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link the link with the control's key, name and outcome
     * @return the linked control
     */
    @Mapping(target = "id", source = "controlId")
    @Mapping(target = "key", source = "controlKey")
    @Mapping(target = "name", source = "controlName")
    ComplianceRequirementControlResponse toControlResponse(ComplianceRequirementControlLinkProjection link);

    /**
     * Purpose:
     * Maps links to the linked controls, keeping their order.
     *
     * Bigger picture:
     * Keeps the control number order the link query
     * ({@link com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository#findRequirementLinks})
     * chose. MapStruct calls {@link #toControlResponse} for each one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param links the links, by control number
     * @return the linked controls, in the same order
     */
    List<ComplianceRequirementControlResponse> toControlResponses(
            List<ComplianceRequirementControlLinkProjection> links);

    /**
     * Purpose:
     * Builds one {@link ComplianceRequirementListResponse}, a row of the Statement of
     * Applicability. A missing {@link ComplianceApplicability} row
     * reads as applicable with no justification; a row whose last decider was deleted
     * leaves the decider fields null.
     *
     * Bigger picture:
     * Hand-written because the row joins a requirement, the organization's optional
     * applicability row, a derived status and the links, which MapStruct cannot combine
     * with these defaults. The requirement and the row hold only IDs, so the caller
     * ({@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl})
     * passes the framework key and the deciding {@link User}, both read once for the
     * whole list. The links go through {@link #toControlResponses}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requirement the requirement
     * @param frameworkKey the key of the requirement's framework
     * @param applicability the organization's applicability row, or null
     * @param updatedBy the member the row names as its last editor, or null when there is none
     * @param status the derived status
     * @param links the organization's links to the requirement
     * @return the row
     */
    default ComplianceRequirementListResponse toRequirementListResponse(
            ComplianceRequirement requirement,
            String frameworkKey,
            ComplianceApplicability applicability,
            User updatedBy,
            ComplianceRequirementStatus status,
            List<ComplianceRequirementControlLinkProjection> links) {
        // 1. Read the decision, applicable by default
        boolean applicable = true;
        String justification = null;
        Instant applicabilityUpdatedAt = null;
        UUID updatedById = null;

        // An organization that never decided on this requirement has no row; then it counts as applicable.
        // Only when a row exists do we take its decision, reason and last editor.
        if (applicability != null) {
            applicable = applicability.isApplicable();
            justification = applicability.getJustification();
            applicabilityUpdatedAt = applicability.getUpdatedAt();
            updatedById = applicability.getUpdatedById();
        }

        // 2. Read the decider's name, absent when the member was deleted
        String updatedByFirstName = null;
        String updatedByLastName = null;

        // The page shows who decided last. A deleted member leaves no user to read, so the names stay empty then.
        if (updatedBy != null) {
            // A member without a profile has no name to show, so only the ID is filled.
            if (updatedBy.getProfile() != null) {
                updatedByFirstName = updatedBy.getProfile().getFirstName();
                updatedByLastName = updatedBy.getProfile().getLastName();
            }
        }

        // 3. Build the row
        return new ComplianceRequirementListResponse(
                requirement.getId(),
                requirement.getKey(),
                frameworkKey,
                requirement.getCode(),
                requirement.getTitle(),
                requirement.getDescription(),
                requirement.getGuidance(),
                requirement.getTheme(),
                applicable,
                justification,
                applicabilityUpdatedAt,
                updatedById,
                updatedByFirstName,
                updatedByLastName,
                status,
                toControlResponses(links));
    }

    /**
     * Purpose:
     * Turns a requirement's list row into its {@link ComplianceRequirementDetailResponse}.
     *
     * Bigger picture:
     * The applicability write, PUT /kazan/compliance/requirements/{requirementId}/applicability,
     * answers with the detail. Building it from the row that
     * {@link #toRequirementListResponse} made keeps one place for the defaults of a
     * missing decision, so the answer and the list row can never disagree. MapStruct
     * copies every component by name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param row the requirement's list row
     * @return the detail response with the same values
     */
    ComplianceRequirementDetailResponse toRequirementDetailResponse(ComplianceRequirementListResponse row);
}
