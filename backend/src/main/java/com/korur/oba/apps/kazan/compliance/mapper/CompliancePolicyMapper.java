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
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Maps policy requests to entities and policies to their response DTOs.
 *
 * Bigger picture:
 * Organization, number, key, status, review dates, retirement and the users are set by
 * the command service, never taken from a body, so a client cannot put a policy in force
 * or date its review by editing it. The controls of a request are written as links by
 * {@link CompliancePolicyMapperHelper}, never by this mapper. The version is never
 * mapped from a request: Hibernate counts it, and the detail response returns it for the
 * client's next write. The users and the sorted control lists are resolved by the caller
 * and passed in, so this mapper only copies.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface CompliancePolicyMapper {

    /**
     * Purpose:
     * Maps a create request to a new policy with its title, owner role, interval and text.
     *
     * Bigger picture:
     * Fills only the fields a client may set. The command service then sets the
     * organization, number, key, draft status and creator, and links the controls. The
     * version starts at 0 and is Hibernate's to count.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request the create request
     * @return the new, unsaved policy
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "controls", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "lastReviewedOn", ignore = true)
    @Mapping(target = "nextReviewOn", ignore = true)
    @Mapping(target = "retiredOn", ignore = true)
    @Mapping(target = "retiredReason", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
    CompliancePolicy toEntity(CompliancePolicyCreateRequest request);

    /**
     * Purpose:
     * Replaces the title, owner role, interval and text of a policy.
     *
     * Bigger picture:
     * An edit overwrites the text in place; the policy keeps no history of it. Status,
     * review dates and retirement belong to the lifecycle actions, so an edit never
     * changes them here; the command service recomputes the next review of an active
     * policy from its last review and the new interval. The version in the request is only
     * compared with the stored one by the validator and never copied, and the control
     * list is replaced by {@link CompliancePolicyMapperHelper#replaceControls}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param policy  the policy to change in place
     * @param request the update request
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "controls", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "lastReviewedOn", ignore = true)
    @Mapping(target = "nextReviewOn", ignore = true)
    @Mapping(target = "retiredOn", ignore = true)
    @Mapping(target = "retiredReason", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
    void updateEntity(@MappingTarget CompliancePolicy policy, CompliancePolicyUpdateRequest request);

    /**
     * Purpose:
     * Maps a policy and its last editor to one row of the policy register. A missing
     * editor leaves the editor names null.
     *
     * Bigger picture:
     * Shapes the rows of GET /kazan/compliance/policies, without the text, so the
     * register stays small. The editor is resolved by the caller for the whole list at once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param policy    the policy
     * @param updatedBy the {@link User} behind the policy's updatedById, or null when there is none
     * @return the list row
     */
    @Mapping(target = "id", source = "policy.id")
    @Mapping(target = "key", source = "policy.key")
    @Mapping(target = "number", source = "policy.number")
    @Mapping(target = "title", source = "policy.title")
    @Mapping(target = "ownerRole", source = "policy.ownerRole")
    @Mapping(target = "status", source = "policy.status")
    @Mapping(target = "reviewIntervalMonths", source = "policy.reviewIntervalMonths")
    @Mapping(target = "lastReviewedOn", source = "policy.lastReviewedOn")
    @Mapping(target = "nextReviewOn", source = "policy.nextReviewOn")
    @Mapping(target = "retiredOn", source = "policy.retiredOn")
    @Mapping(target = "updatedById", source = "policy.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "policy.createdAt")
    @Mapping(target = "updatedAt", source = "policy.updatedAt")
    CompliancePolicyListResponse toListResponse(CompliancePolicy policy, User updatedBy);

    /**
     * Purpose:
     * Maps a policy, its creator and last editor, and its controls to the policy detail.
     * A missing user leaves that user's names null.
     *
     * Bigger picture:
     * Shapes the single policy that GET /kazan/compliance/policies/{policyId} and every
     * policy write return. The caller orders the controls by control number and the
     * control IDs by their text form, since that order is a promise of the API.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param policy     the policy
     * @param createdBy  the {@link User} behind the policy's createdById, or null when there is none
     * @param updatedBy  the {@link User} behind the policy's updatedById, or null when there is none
     * @param controls   the controls the policy backs, by control number
     * @param controlIds the IDs of those controls, sorted, never null
     * @return the detail response
     */
    @Mapping(target = "id", source = "policy.id")
    @Mapping(target = "key", source = "policy.key")
    @Mapping(target = "number", source = "policy.number")
    @Mapping(target = "title", source = "policy.title")
    @Mapping(target = "ownerRole", source = "policy.ownerRole")
    @Mapping(target = "body", source = "policy.body")
    @Mapping(target = "status", source = "policy.status")
    @Mapping(target = "reviewIntervalMonths", source = "policy.reviewIntervalMonths")
    @Mapping(target = "lastReviewedOn", source = "policy.lastReviewedOn")
    @Mapping(target = "nextReviewOn", source = "policy.nextReviewOn")
    @Mapping(target = "retiredOn", source = "policy.retiredOn")
    @Mapping(target = "retiredReason", source = "policy.retiredReason")
    @Mapping(target = "controls", source = "controls")
    @Mapping(target = "controlIds", source = "controlIds")
    @Mapping(target = "createdById", source = "policy.createdById")
    @Mapping(target = "createdByFirstName", source = "createdBy.profile.firstName")
    @Mapping(target = "createdByLastName", source = "createdBy.profile.lastName")
    @Mapping(target = "updatedById", source = "policy.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "policy.createdAt")
    @Mapping(target = "updatedAt", source = "policy.updatedAt")
    @Mapping(target = "version", source = "policy.version")
    CompliancePolicyDetailResponse toDetailResponse(CompliancePolicy policy, User createdBy, User updatedBy,
                                                    List<ComplianceControl> controls, List<UUID> controlIds);

    /**
     * Purpose:
     * Maps a control a policy backs to the control as the policy shows it.
     *
     * Bigger picture:
     * Uses the same control summary as requirements, risks and evidence, so every
     * register shows a linked control the same way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param control the linked control
     * @return the control summary
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "key", source = "key")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "outcome", source = "outcome")
    ComplianceRequirementControlResponse toControlResponse(ComplianceControl control);

    /**
     * Purpose:
     * Maps the controls a policy backs to their summaries, keeping their order.
     *
     * Bigger picture:
     * MapStruct calls {@link #toControlResponse} for each control, and
     * {@link #toDetailResponse} uses it for the controls of the detail.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param controls the controls, by control number
     * @return the control summaries, in the same order
     */
    List<ComplianceRequirementControlResponse> toControlResponses(List<ComplianceControl> controls);
}
