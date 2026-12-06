package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.List;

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
 * never stored, and so is whether a requirement without an applicability row applies,
 * so the mapper only copies fields and holds no rule.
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
     * Applicability, from a requirement, the organization's optional
     * {@link ComplianceApplicability} row, its last decider and the linked controls.
     *
     * Bigger picture:
     * The requirement and the row hold only IDs, so the caller
     * ({@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl})
     * passes the framework key and the deciding {@link User}, both read once for the whole
     * list, and decides whether the requirement applies, since a missing row counting as
     * applicable is a rule of the service, not of the mapping. The decision fields read
     * through the row and the names through the decider's profile; MapStruct leaves a field
     * null when the row, the decider or the profile is missing, so an undecided requirement,
     * a deleted decider and a decider without a profile still map to a valid row. The links
     * go through {@link #toControlResponses}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requirement the requirement
     * @param frameworkKey the key of the requirement's framework
     * @param applicability the organization's applicability row, or null
     * @param updatedBy the member the row names as its last editor, or null when there is none
     * @param applicable whether the requirement applies to the organization, decided by the service
     * @param status the derived status
     * @param links the organization's links to the requirement
     * @return the row
     */
    @Mapping(target = "id", source = "requirement.id")
    @Mapping(target = "key", source = "requirement.key")
    @Mapping(target = "frameworkKey", source = "frameworkKey")
    @Mapping(target = "code", source = "requirement.code")
    @Mapping(target = "title", source = "requirement.title")
    @Mapping(target = "description", source = "requirement.description")
    @Mapping(target = "guidance", source = "requirement.guidance")
    @Mapping(target = "theme", source = "requirement.theme")
    @Mapping(target = "applicable", source = "applicable")
    @Mapping(target = "justification", source = "applicability.justification")
    @Mapping(target = "applicabilityUpdatedAt", source = "applicability.updatedAt")
    @Mapping(target = "applicabilityUpdatedById", source = "applicability.updatedById")
    @Mapping(target = "applicabilityUpdatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "applicabilityUpdatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "status", source = "status")
    @Mapping(target = "controls", source = "links")
    ComplianceRequirementListResponse toRequirementListResponse(ComplianceRequirement requirement,
                                                                String frameworkKey,
                                                                ComplianceApplicability applicability,
                                                                User updatedBy,
                                                                boolean applicable,
                                                                ComplianceRequirementStatus status,
                                                                List<ComplianceRequirementControlLinkProjection> links);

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
