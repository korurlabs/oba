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
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskReviewCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskApproverResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskOwnerResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskReviewResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskReviewerResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskVulnerabilityResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRiskReview;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Maps risk requests to entities and risks to their response DTOs.
 *
 * Bigger picture:
 * Organization, number, key and the users are set by the service, and the score is
 * computed by the database, never taken from a body. The assets of a create request,
 * and the asset, control and vulnerability sets of an update request, are written
 * as links by the service, never by this mapper. The
 * version is never mapped from a request: Hibernate counts it, and the detail
 * response returns it for the client's next write. Texts are copied as sent: stripping
 * them, and storing a blank optional text as null, is input normalisation the command
 * service does, not a field copy. The level of the score, the severities of the
 * vulnerabilities, the requirements of the risk (those met by its controls) and the
 * sorted ID lists are derived by the caller on every read and passed in, so a changed
 * requirement of a control shows on the risk at once and this mapper only copies. The owner's names and position
 * are read the same way, so a member's new position shows on every risk they own at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-17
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
    @Mapping(target = "controls", ignore = true)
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
    @Mapping(target = "lastReviewedOn", ignore = true)
    @Mapping(target = "nextReviewOn", ignore = true)
    @Mapping(target = "approval", ignore = true)
    @Mapping(target = "approvedOn", ignore = true)
    @Mapping(target = "approvedById", ignore = true)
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
    @Mapping(target = "controls", ignore = true)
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
    @Mapping(target = "lastReviewedOn", ignore = true)
    @Mapping(target = "nextReviewOn", ignore = true)
    @Mapping(target = "approval", ignore = true)
    @Mapping(target = "approvedOn", ignore = true)
    @Mapping(target = "approvedById", ignore = true)
    void updateEntity(@MappingTarget ComplianceRisk risk, ComplianceRiskUpdateRequest request);

    /**
     * Purpose:
     * Maps a risk, its links and the values its caller derived to its
     * {@link ComplianceRiskListResponse}, one row of the risk register. A missing editor
     * or profile leaves the editor names null.
     *
     * Bigger picture:
     * Shapes the rows of GET /kazan/compliance/risks. The level, the asset criticalities,
     * the vulnerability severities, the controls chosen to treat the risk and the
     * requirements (the distinct requirements those controls meet) come from the caller,
     * which holds the calculators and the link queries, so the mapper stays free of rules. The requirement links are copied through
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
     * @param owner            the owner of the risk, built by {@link #toOwnerResponse}
     * @param ownerPositions   the positions the owner holds in the organization, in the order of the position
     *                         list; empty when none is set
     * @param approvedBy       the member who approved the risk, built by {@link #toApproverResponse}, or null
     * @param level            the level of the risk's score
     * @param assets           the risk's assets with their criticality, by asset number
     * @param requirementLinks the distinct requirements met by the risk's controls, in framework and document order
     * @param controls         the controls chosen to treat the risk, by control number
     * @param vulnerabilities  the risk's live vulnerabilities with their severity, by vulnerability number
     * @param reviewOverdue    whether the risk's review is overdue, decided by the caller on the business day
     * @return the list row
     */
    @Mapping(target = "id", source = "risk.id")
    @Mapping(target = "key", source = "risk.key")
    @Mapping(target = "number", source = "risk.number")
    @Mapping(target = "title", source = "risk.title")
    @Mapping(target = "category", source = "risk.category")
    @Mapping(target = "description", source = "risk.description")
    @Mapping(target = "owner", source = "owner")
    @Mapping(target = "ownerPositions", source = "ownerPositions")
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
    @Mapping(target = "approvedBy", source = "approvedBy")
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
    @Mapping(target = "lastReviewedOn", source = "risk.lastReviewedOn")
    @Mapping(target = "nextReviewOn", source = "risk.nextReviewOn")
    @Mapping(target = "reviewOverdue", source = "reviewOverdue")
    ComplianceRiskListResponse toListResponse(ComplianceRisk risk, User updatedBy,
                                              ComplianceRiskOwnerResponse owner,
                                              List<OrganizationMemberPosition> ownerPositions,
                                              ComplianceRiskApproverResponse approvedBy,
                                              ComplianceRiskLevel level,
                                              List<ComplianceAssetSummaryResponse> assets,
                                              List<ComplianceRiskRequirementLinkProjection> requirementLinks,
                                              List<ComplianceRequirementControlResponse> controls,
                                              List<ComplianceRiskVulnerabilityResponse> vulnerabilities,
                                              boolean reviewOverdue);

    /**
     * Purpose:
     * Maps a risk, its links and the values its caller derived to its
     * {@link ComplianceRiskDetailResponse}: the fields of its list row, the sorted IDs of its
     * assets, controls and vulnerabilities, and its version.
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
     * @param owner            the owner of the risk, built by {@link #toOwnerResponse}
     * @param ownerPositions   the positions the owner holds in the organization, in the order of the position
     *                         list; empty when none is set
     * @param approvedBy       the member who approved the risk, built by {@link #toApproverResponse}, or null
     * @param level            the level of the risk's score
     * @param assets           the risk's assets with their criticality, by asset number
     * @param requirementLinks the distinct requirements met by the risk's controls, in framework and document order
     * @param controls         the controls chosen to treat the risk, by control number
     * @param vulnerabilities  the risk's live vulnerabilities with their severity, by vulnerability number
     * @param assetIds         the IDs of the risk's assets, sorted, never null
     * @param controlIds       the IDs of the risk's controls, sorted, never null
     * @param vulnerabilityIds the IDs of the risk's vulnerabilities, sorted, never null
     * @param reviewOverdue    whether the risk's review is overdue, decided by the caller on the business day
     * @param reviews          the review history of the risk, newest review day first, then newest record first
     * @return the detail response
     */
    @Mapping(target = "id", source = "risk.id")
    @Mapping(target = "key", source = "risk.key")
    @Mapping(target = "number", source = "risk.number")
    @Mapping(target = "title", source = "risk.title")
    @Mapping(target = "category", source = "risk.category")
    @Mapping(target = "description", source = "risk.description")
    @Mapping(target = "owner", source = "owner")
    @Mapping(target = "ownerPositions", source = "ownerPositions")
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
    @Mapping(target = "approvedBy", source = "approvedBy")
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
    @Mapping(target = "controlIds", source = "controlIds")
    @Mapping(target = "vulnerabilityIds", source = "vulnerabilityIds")
    @Mapping(target = "version", source = "risk.version")
    @Mapping(target = "lastReviewedOn", source = "risk.lastReviewedOn")
    @Mapping(target = "nextReviewOn", source = "risk.nextReviewOn")
    @Mapping(target = "reviewOverdue", source = "reviewOverdue")
    @Mapping(target = "reviews", source = "reviews")
    ComplianceRiskDetailResponse toDetailResponse(ComplianceRisk risk, User updatedBy,
                                                  ComplianceRiskOwnerResponse owner,
                                                  List<OrganizationMemberPosition> ownerPositions,
                                                  ComplianceRiskApproverResponse approvedBy,
                                                  ComplianceRiskLevel level,
                                                  List<ComplianceAssetSummaryResponse> assets,
                                                  List<ComplianceRiskRequirementLinkProjection> requirementLinks,
                                                  List<ComplianceRequirementControlResponse> controls,
                                                  List<ComplianceRiskVulnerabilityResponse> vulnerabilities,
                                                  List<UUID> assetIds, List<UUID> controlIds,
                                                  List<UUID> vulnerabilityIds, boolean reviewOverdue,
                                                  List<ComplianceRiskReviewResponse> reviews);

    /**
     * Purpose:
     * Maps a review request to a new review without organization, risk, creator or reviewers.
     *
     * Bigger picture:
     * Fills only the fields a client sends about the review itself. The organization, the risk and the creator come
     * from the request's checked context, and the reviewer ids from the members the risk validator resolved, so the
     * service sets them. The note is copied as sent and stripped by the service.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param request the review request
     * @return the new, unsaved review
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "riskId", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "reviewerIds", ignore = true)
    ComplianceRiskReview toReviewEntity(ComplianceRiskReviewCreateRequest request);

    /**
     * Purpose:
     * Maps a review and its reviewers to its {@link ComplianceRiskReviewResponse}.
     *
     * Bigger picture:
     * Shapes one entry of the review history of {@link ComplianceRiskDetailResponse}. The reviewers come from the
     * caller, which loads the users of the whole history in one call and maps each with
     * {@link #toReviewerResponse}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param review the review
     * @param reviewers the reviewers of the review, sorted by id text
     * @return the review response
     */
    @Mapping(target = "id", source = "review.id")
    @Mapping(target = "reviewedOn", source = "review.reviewedOn")
    @Mapping(target = "outcome", source = "review.outcome")
    @Mapping(target = "note", source = "review.note")
    @Mapping(target = "nextReviewOn", source = "review.nextReviewOn")
    @Mapping(target = "reviewers", source = "reviewers")
    @Mapping(target = "createdById", source = "review.createdById")
    @Mapping(target = "createdAt", source = "review.createdAt")
    ComplianceRiskReviewResponse toReviewResponse(ComplianceRiskReview review,
                                                  List<ComplianceRiskReviewerResponse> reviewers);

    /**
     * Purpose:
     * Maps a reviewer id and the user behind it to a {@link ComplianceRiskReviewerResponse}. A missing user or
     * profile leaves the names null.
     *
     * Bigger picture:
     * A review keeps its reviewer ids after a user leaves, so the id comes from the review and the names from the
     * user the caller found, if any.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param reviewerId the user id stored on the review
     * @param reviewer the {@link User} behind the id, or null when it is gone
     * @return the reviewer response
     */
    @Mapping(target = "id", source = "reviewerId")
    @Mapping(target = "firstName", source = "reviewer.profile.firstName")
    @Mapping(target = "lastName", source = "reviewer.profile.lastName")
    ComplianceRiskReviewerResponse toReviewerResponse(UUID reviewerId, User reviewer);

    /**
     * Purpose:
     * Maps the owner id of a risk and the user behind it to a {@link ComplianceRiskOwnerResponse}. A missing user or
     * profile leaves the names null.
     *
     * Bigger picture:
     * A risk keeps its owner id after the user leaves, so the id comes from the risk and the names from the user the
     * caller found, if any.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param ownerId the owner id stored on the risk
     * @param owner the {@link User} behind the id, or null when it is gone
     * @return the owner response
     */
    @Mapping(target = "id", source = "ownerId")
    @Mapping(target = "firstName", source = "owner.profile.firstName")
    @Mapping(target = "lastName", source = "owner.profile.lastName")
    ComplianceRiskOwnerResponse toOwnerResponse(UUID ownerId, User owner);

    /**
     * Purpose:
     * Maps the approver id of a risk and the user behind it to a {@link ComplianceRiskApproverResponse}. A missing
     * user or profile leaves the names null.
     *
     * Bigger picture:
     * An approval is an audit record and keeps its approver id after the user leaves, so the id comes from the risk
     * and the names from the user the caller found, if any. The caller passes no id for a risk without an approver
     * and shows no approver then.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param approvedById the approver id stored on the risk
     * @param approver the {@link User} behind the id, or null when it is gone
     * @return the approver response
     */
    @Mapping(target = "id", source = "approvedById")
    @Mapping(target = "firstName", source = "approver.profile.firstName")
    @Mapping(target = "lastName", source = "approver.profile.lastName")
    ComplianceRiskApproverResponse toApproverResponse(UUID approvedById, User approver);

    /**
     * Purpose:
     * Maps a requirement link to the linked requirement as the risk shows it.
     *
     * Bigger picture:
     * Shows on a risk a requirement one of its controls meets, without loading the
     * requirement entity. {@link #toRequirementResponses} calls it for each link.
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
     * Maps a control link of a risk to the control as the risk shows it.
     *
     * Bigger picture:
     * Shows on a risk a control chosen to treat it, without loading the control entity.
     * The caller maps each link of the risk's control link query with this method.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-09
     * @param link the control link of the risk
     * @return the control summary
     */
    @Mapping(target = "id", source = "controlId")
    @Mapping(target = "key", source = "controlKey")
    @Mapping(target = "name", source = "controlName")
    @Mapping(target = "outcome", source = "outcome")
    ComplianceRequirementControlResponse toControlResponse(ComplianceControlLinkProjection link);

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
}
