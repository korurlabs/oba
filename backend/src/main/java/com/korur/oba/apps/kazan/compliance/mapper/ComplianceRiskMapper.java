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
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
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
 * version is never mapped from a request: Hibernate counts it, and the detail
 * response returns it for the client's next write. Texts are copied as sent: stripping
 * them, and storing a blank optional text as null, is input normalisation the command
 * service does, not a field copy. The level of the score, the severities of the
 * vulnerabilities, the controls of the risk and the sorted ID lists are derived by the
 * caller on every read and passed in, so a changed control link shows on the risk at
 * once and this mapper only copies.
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
    void updateEntity(@MappingTarget ComplianceRisk risk, ComplianceRiskUpdateRequest request);

    /**
     * Purpose:
     * Maps a risk, its links and the values its caller derived to its
     * {@link ComplianceRiskListResponse}, one row of the risk register. A missing editor
     * or profile leaves the editor names null.
     *
     * Bigger picture:
     * Shapes the rows of GET /kazan/compliance/risks. The level, the asset criticalities,
     * the vulnerability severities and the controls (the distinct controls of the risk's
     * requirements) come from the caller, which holds the calculators and the link
     * queries, so the mapper stays free of rules. The requirement links are copied through
     * {@link #toRequirementResponses}. The editor's id is the risk's own
     * {@link ComplianceRisk#getUpdatedById()}; its name comes from the {@link User} the caller
     * resolved, for a whole page at once, through
     * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk             the risk
     * @param updatedBy        the {@link User} behind the risk's updatedById, or null when there is none
     * @param level            the level of the risk's score
     * @param assets           the risk's assets with their criticality, by asset number
     * @param requirementLinks the risk's requirement links, in framework and document order
     * @param controls         the distinct controls of the risk's requirements, by control number
     * @param vulnerabilities  the risk's live vulnerabilities with their severity, by vulnerability number
     * @return the list row
     */
    @Mapping(target = "id", source = "risk.id")
    @Mapping(target = "key", source = "risk.key")
    @Mapping(target = "number", source = "risk.number")
    @Mapping(target = "title", source = "risk.title")
    @Mapping(target = "category", source = "risk.category")
    @Mapping(target = "description", source = "risk.description")
    @Mapping(target = "ownerRole", source = "risk.ownerRole")
    @Mapping(target = "likelihood", source = "risk.likelihood")
    @Mapping(target = "impact", source = "risk.impact")
    @Mapping(target = "score", source = "risk.score")
    @Mapping(target = "level", source = "level")
    @Mapping(target = "treatment", source = "risk.treatment")
    @Mapping(target = "treatmentPlan", source = "risk.treatmentPlan")
    @Mapping(target = "residualLevel", source = "risk.residualLevel")
    @Mapping(target = "status", source = "risk.status")
    @Mapping(target = "approval", source = "risk.approval")
    @Mapping(target = "approvedOn", source = "risk.approvedOn")
    @Mapping(target = "approvedBy", source = "risk.approvedBy")
    @Mapping(target = "acceptanceJustification", source = "risk.acceptanceJustification")
    @Mapping(target = "assets", source = "assets")
    @Mapping(target = "requirements", source = "requirementLinks")
    @Mapping(target = "controls", source = "controls")
    @Mapping(target = "vulnerabilities", source = "vulnerabilities")
    @Mapping(target = "updatedById", source = "risk.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "risk.createdAt")
    @Mapping(target = "updatedAt", source = "risk.updatedAt")
    ComplianceRiskListResponse toListResponse(ComplianceRisk risk, User updatedBy, ComplianceRiskLevel level,
                                              List<ComplianceAssetSummaryResponse> assets,
                                              List<ComplianceRiskRequirementLinkProjection> requirementLinks,
                                              List<ComplianceRequirementControlResponse> controls,
                                              List<ComplianceRiskVulnerabilityResponse> vulnerabilities);

    /**
     * Purpose:
     * Maps a risk, its links and the values its caller derived to its
     * {@link ComplianceRiskDetailResponse}: the fields of its list row, the sorted IDs of its
     * assets, requirements and vulnerabilities, and its version.
     *
     * Bigger picture:
     * Shapes the single risk that GET and PUT /kazan/compliance/risks/{riskId} and
     * POST /kazan/compliance/risks return. It copies the same sources as
     * {@link #toListResponse}, so a row and a detail always show the same values. The
     * caller reads the IDs from the risk's own link sets, not from the display links, so a
     * link to a vulnerability that was deleted since still travels back with an unchanged
     * update, and sorts them by their text form, since the order is a promise of the API.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk             the risk
     * @param updatedBy        the {@link User} behind the risk's updatedById, or null when there is none
     * @param level            the level of the risk's score
     * @param assets           the risk's assets with their criticality, by asset number
     * @param requirementLinks the risk's requirement links, in framework and document order
     * @param controls         the distinct controls of the risk's requirements, by control number
     * @param vulnerabilities  the risk's live vulnerabilities with their severity, by vulnerability number
     * @param assetIds         the IDs of the risk's assets, sorted, never null
     * @param requirementIds   the IDs of the risk's requirements, of every framework, sorted, never null
     * @param vulnerabilityIds the IDs of the risk's vulnerabilities, sorted, never null
     * @return the detail response
     */
    @Mapping(target = "id", source = "risk.id")
    @Mapping(target = "key", source = "risk.key")
    @Mapping(target = "number", source = "risk.number")
    @Mapping(target = "title", source = "risk.title")
    @Mapping(target = "category", source = "risk.category")
    @Mapping(target = "description", source = "risk.description")
    @Mapping(target = "ownerRole", source = "risk.ownerRole")
    @Mapping(target = "likelihood", source = "risk.likelihood")
    @Mapping(target = "impact", source = "risk.impact")
    @Mapping(target = "score", source = "risk.score")
    @Mapping(target = "level", source = "level")
    @Mapping(target = "treatment", source = "risk.treatment")
    @Mapping(target = "treatmentPlan", source = "risk.treatmentPlan")
    @Mapping(target = "residualLevel", source = "risk.residualLevel")
    @Mapping(target = "status", source = "risk.status")
    @Mapping(target = "approval", source = "risk.approval")
    @Mapping(target = "approvedOn", source = "risk.approvedOn")
    @Mapping(target = "approvedBy", source = "risk.approvedBy")
    @Mapping(target = "acceptanceJustification", source = "risk.acceptanceJustification")
    @Mapping(target = "assets", source = "assets")
    @Mapping(target = "requirements", source = "requirementLinks")
    @Mapping(target = "controls", source = "controls")
    @Mapping(target = "vulnerabilities", source = "vulnerabilities")
    @Mapping(target = "updatedById", source = "risk.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "risk.createdAt")
    @Mapping(target = "updatedAt", source = "risk.updatedAt")
    @Mapping(target = "assetIds", source = "assetIds")
    @Mapping(target = "requirementIds", source = "requirementIds")
    @Mapping(target = "vulnerabilityIds", source = "vulnerabilityIds")
    @Mapping(target = "version", source = "risk.version")
    ComplianceRiskDetailResponse toDetailResponse(ComplianceRisk risk, User updatedBy, ComplianceRiskLevel level,
                                                  List<ComplianceAssetSummaryResponse> assets,
                                                  List<ComplianceRiskRequirementLinkProjection> requirementLinks,
                                                  List<ComplianceRequirementControlResponse> controls,
                                                  List<ComplianceRiskVulnerabilityResponse> vulnerabilities,
                                                  List<UUID> assetIds, List<UUID> requirementIds,
                                                  List<UUID> vulnerabilityIds);

    /**
     * Purpose:
     * Maps a requirement link to the linked requirement as the risk shows it.
     *
     * Bigger picture:
     * Shows on a risk a requirement it relates to, without loading the requirement
     * entity. {@link #toRequirementResponses} calls it for each link.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link the link
     * @return the requirement summary
     */
    @Mapping(target = "id", source = "requirementId")
    @Mapping(target = "key", source = "requirementKey")
    @Mapping(target = "code", source = "code")
    @Mapping(target = "title", source = "title")
    ComplianceControlRequirementResponse toRequirementResponse(ComplianceRiskRequirementLinkProjection link);

    /**
     * Purpose:
     * Maps requirement links to the linked requirements, keeping their order.
     *
     * Bigger picture:
     * Keeps the framework and document order the link query returned. MapStruct calls
     * {@link #toRequirementResponse} for each link, and {@link #toListResponse} and
     * {@link #toDetailResponse} use it for their requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param links the links, in framework and document order
     * @return the requirements, in the same order
     */
    List<ComplianceControlRequirementResponse> toRequirementResponses(
            List<ComplianceRiskRequirementLinkProjection> links);

    /**
     * Purpose:
     * Maps a requirement's control link to the control as the risk shows it.
     *
     * Bigger picture:
     * The caller picks the distinct controls of the risk's requirements from the control
     * links and maps each with this method, so the rule which controls treat a risk stays
     * with the caller.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link the control link of one of the risk's requirements
     * @return the control summary
     */
    @Mapping(target = "id", source = "controlId")
    @Mapping(target = "key", source = "controlKey")
    @Mapping(target = "name", source = "controlName")
    @Mapping(target = "outcome", source = "outcome")
    ComplianceRequirementControlResponse toControlResponse(ComplianceRequirementControlLinkProjection link);

    /**
     * Purpose:
     * Maps a vulnerability link and the severity its caller derived to the vulnerability as
     * the risk shows it.
     *
     * Bigger picture:
     * The caller derives the severity from the impact score with
     * {@link VulnerabilitySeverity#fromScore}, the
     * same way the vulnerability register does, so both show the same band.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link     the link to a live vulnerability
     * @param severity the severity band of the link's impact score
     * @return the vulnerability summary
     */
    @Mapping(target = "id", source = "link.vulnerabilityId")
    @Mapping(target = "key", source = "link.vulnerabilityKey")
    @Mapping(target = "title", source = "link.vulnerabilityTitle")
    @Mapping(target = "severity", source = "severity")
    @Mapping(target = "status", source = "link.status")
    ComplianceRiskVulnerabilityResponse toVulnerabilityResponse(ComplianceRiskVulnerabilityLinkProjection link,
                                                                VulnerabilitySeverity severity);

    /**
     * Purpose:
     * Maps the risk side of a vulnerability link and the level its caller derived to the
     * summary the vulnerability response lists.
     *
     * Bigger picture:
     * The vulnerability detail shows its risks from the link projection, so no risk
     * entity is loaded per link. The level is passed in because the caller already
     * computed it from the risk score with the level calculator.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param link  the vulnerability link with the risk's key, title and score
     * @param level the level of the risk score
     * @return the risk summary
     */
    @Mapping(target = "id", source = "link.riskId")
    @Mapping(target = "key", source = "link.riskKey")
    @Mapping(target = "title", source = "link.riskTitle")
    @Mapping(target = "level", source = "level")
    ComplianceRiskSummaryResponse toSummaryResponse(ComplianceRiskVulnerabilityLinkProjection link,
                                                    ComplianceRiskLevel level);

    /**
     * Purpose:
     * Maps a risk and the level its caller derived to the summary a linked ticket shows.
     *
     * Bigger picture:
     * A ticket that treats a risk shows its key, title and level, enough to judge the
     * work and open the risk. The level is passed in because the caller computes it from
     * the risk score with the level calculator.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param risk  the live risk
     * @param level the level of the risk score
     * @return the risk summary
     */
    @Mapping(target = "id", source = "risk.id")
    @Mapping(target = "key", source = "risk.key")
    @Mapping(target = "title", source = "risk.title")
    @Mapping(target = "level", source = "level")
    ComplianceRiskSummaryResponse toSummaryResponse(ComplianceRisk risk, ComplianceRiskLevel level);
}
