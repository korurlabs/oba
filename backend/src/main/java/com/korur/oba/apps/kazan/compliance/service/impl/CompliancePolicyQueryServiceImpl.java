package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.CompliancePolicyServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapper;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyQueryService;
import com.korur.oba.apps.kazan.compliance.specification.CompliancePolicySpecification;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePolicyValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Implements {@link CompliancePolicyQueryService}: the reads of an organization's policy
 * register.
 *
 * Bigger picture:
 * A list row carries neither text nor controls, so a list is one policy query, one
 * user query and one owner positions query whatever its length. The detail reads the
 * controls of its one policy.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-19
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompliancePolicyQueryServiceImpl implements CompliancePolicyQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePolicyQueryServiceImpl.class);

    // Reads the organization's policies.
    private final CompliancePolicyRepository policyRepository;

    // Builds the policy responses.
    private final CompliancePolicyMapper policyMapper;

    // Refuses a single read of a policy the organization does not have, with the register's one 404.
    private final CompliancePolicyValidator policyValidator;

    // Loads the creators, last editors and owners of the policies in one call.
    private final ComplianceUserLookup userLookup;

    // Reads the positions the owners of the policies hold in the organization, in one call per list or detail.
    private final OrganizationMemberQueryService organizationMemberQueryService;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the organization's policies that match the filters, in the requested order,
     * without their text.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/policies, for the register and for the policies of one
     * control. Not paged, since a register holds tens of policies.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query the optional filters and the sort
     * @return the matching policies
     */
    @Override
    public List<CompliancePolicyListResponse> listPolicies(UUID organizationId, CompliancePolicyQueryRequest query) {
        // Record which organization asks for its register, so a slow or surprising list can be traced to its request.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICIES_LISTING, organizationId);
        // Read the organization's policies that match the filters, in the order the register asked for.
        List<CompliancePolicy> matchingPolicies = policyRepository.findAll(
                CompliancePolicySpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        // Put together each row with the members who last saved and who own it, and the owner's positions.
        List<CompliancePolicyListResponse> policyList = buildPolicyList(organizationId, matchingPolicies);
        // Record how many policies the register shows, to explain a list that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICIES_LISTED, organizationId, policyList.size());
        return policyList;
    }

    /**
     * Purpose:
     * Reads one live policy of the organization with its text, controls, users and version.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/policies/{policyId}. The lookup is scoped by organization
     * and leaves deleted policies out, so another organization's policy and a deleted one
     * both read as missing, through {@link CompliancePolicyValidator#ensurePolicyExists},
     * the same check every policy write uses.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param policyId the policy
     * @return the policy's {@link CompliancePolicyDetailResponse}
     * @throws NotFoundException if the organization has no live policy with the ID
     */
    @Override
    public CompliancePolicyDetailResponse getPolicy(UUID organizationId, UUID policyId) {
        // Record which policy is asked for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICY_READING, policyId, organizationId);
        // Load the live policy of this organization; a deleted or foreign policy is answered as missing.
        CompliancePolicy policy = policyValidator.ensurePolicyExists(organizationId, policyId);
        // Answer with the same detail a write of the policy returns.
        CompliancePolicyDetailResponse policyDetail = toDetailResponse(organizationId, policy);
        // Record that the policy was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICY_READ, policyId, organizationId);
        return policyDetail;
    }

    /**
     * Purpose:
     * Builds the detail response of a policy with its controls, users, owner and version.
     *
     * Bigger picture:
     * Used by the single read and by every policy write, so both answer with the same
     * values. The controls are shown by control number, and their IDs are sorted by text
     * for the edit screen to send back. The owner's positions are read from the owner's
     * membership in this organization on every read, so a changed position shows at once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-19
     * @param organizationId the organization of the request
     * @param policy the policy
     * @return the detail response
     */
    @Override
    public CompliancePolicyDetailResponse toDetailResponse(UUID organizationId, CompliancePolicy policy) {
        // Record which policy's detail is built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICY_DETAIL_BUILDING, policy.getId(), organizationId);
        // Show the controls the policy backs in control number order, as every control list of the register does.
        List<ComplianceControl> controlsInNumberOrder = selectControlsInNumberOrder(policy.getControls());
        // The edit screen sends the control IDs back, so they come in the order the database sorts UUIDs.
        List<UUID> controlsInTheOrderTheDatabaseSorts = listControlsInTheOrderTheDatabaseSorts(policy.getControls());
        // Load the members who created, last saved and own the policy in one call.
        Map<UUID, User> creatorEditorAndOwner = userLookup.usersByIds(findCreatorEditorAndOwner(policy));
        // Read the positions the owner holds in this organization in one call.
        Map<UUID, List<OrganizationMemberPosition>> ownerPositions =
                organizationMemberQueryService.findPositionsByUserIds(organizationId, List.of(policy.getOwnerId()));
        // Put together the detail from the policy, its users, its owner with their positions and its controls. An
        // owner who is gone keeps the id and shows null names.
        CompliancePolicyDetailResponse policyDetail = policyMapper.toDetailResponse(policy,
                creatorEditorAndOwner.get(policy.getCreatedById()), creatorEditorAndOwner.get(policy.getUpdatedById()),
                policyMapper.toOwnerResponse(policy.getOwnerId(), creatorEditorAndOwner.get(policy.getOwnerId())),
                findPositionsOfTheOwner(policy, ownerPositions), controlsInNumberOrder,
                controlsInTheOrderTheDatabaseSorts);
        // Record how many controls the policy backs.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICY_DETAIL_BUILT, policy.getId(), organizationId,
                policyDetail.controlIds().size());
        return policyDetail;
    }

    /**
     * Purpose:
     * Builds the list rows of these policies, in their order, each with its last editor,
     * its owner and the owner's positions.
     *
     * Bigger picture:
     * The editors and owners of all rows are loaded in one user call, and the owners'
     * positions in one more call, so the list does not query once per policy. No policies
     * means no user and no positions query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-19
     * @param organizationId the organization of the request, whose positions the owners hold
     * @param policies the policies, in the order of the answer
     * @return one row per policy
     */
    private List<CompliancePolicyListResponse> buildPolicyList(UUID organizationId, List<CompliancePolicy> policies) {
        List<CompliancePolicyListResponse> policyList = new ArrayList<>();
        // No policies means nothing to show, so no user or positions query runs for nothing.
        if (policies.isEmpty()) {
            return policyList;
        }
        List<UUID> editorsAndOwners = new ArrayList<>();
        List<UUID> owners = new ArrayList<>();
        // Note the last editor and the owner of every listed policy; a null editor ID is skipped by the user lookup.
        for (CompliancePolicy policy : policies) {
            editorsAndOwners.add(policy.getUpdatedById());
            editorsAndOwners.add(policy.getOwnerId());
            owners.add(policy.getOwnerId());
        }
        Map<UUID, User> users = userLookup.usersByIds(editorsAndOwners);
        Map<UUID, List<OrganizationMemberPosition>> ownerPositions =
                organizationMemberQueryService.findPositionsByUserIds(organizationId, owners);
        // Describe every policy in the order of the input, each with the member who last saved it and its owner. An
        // owner who is gone keeps the id and shows null names.
        for (CompliancePolicy policy : policies) {
            policyList.add(policyMapper.toListResponse(policy, users.get(policy.getUpdatedById()),
                    policyMapper.toOwnerResponse(policy.getOwnerId(), users.get(policy.getOwnerId())),
                    findPositionsOfTheOwner(policy, ownerPositions)));
        }
        return policyList;
    }

    /**
     * Purpose:
     * Collects the IDs of the members who created, last saved and own the policy.
     *
     * Bigger picture:
     * Feeds the one user query of a detail. The creator's and the editor's ID are null once
     * their member is deleted; the list accepts that null and the user lookup skips it. The
     * owner's ID is never null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-19
     * @param policy the policy
     * @return the creator's, the editor's and the owner's ID
     */
    private static List<UUID> findCreatorEditorAndOwner(CompliancePolicy policy) {
        List<UUID> creatorEditorAndOwner = new ArrayList<>();
        creatorEditorAndOwner.add(policy.getCreatedById());
        creatorEditorAndOwner.add(policy.getUpdatedById());
        creatorEditorAndOwner.add(policy.getOwnerId());
        return creatorEditorAndOwner;
    }

    /**
     * Purpose:
     * Returns the positions the policy's owner holds in the organization, in the order of
     * the position list.
     *
     * Bigger picture:
     * The grouped positions have no entry for an owner without a position or without a
     * membership; both show an empty list, never null, so a client reads one shape.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param policy the policy
     * @param ownerPositions the positions read for the list or the detail, by user ID
     * @return the owner's positions; empty when there are none
     */
    private static List<OrganizationMemberPosition> findPositionsOfTheOwner(CompliancePolicy policy,
            Map<UUID, List<OrganizationMemberPosition>> ownerPositions) {
        List<OrganizationMemberPosition> positions = ownerPositions.get(policy.getOwnerId());
        // An owner without a position has no grouped entry.
        if (positions == null) {
            return List.of();
        }
        return positions;
    }

    /**
     * Purpose:
     * Orders the controls a policy backs by control number.
     *
     * Bigger picture:
     * The policy holds its controls in an unordered set; the number is unique within the
     * organization, so it gives one stable order, KCTL-9 before KCTL-10.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param controls the controls of the policy
     * @return the same controls, by control number
     */
    private static List<ComplianceControl> selectControlsInNumberOrder(Collection<ComplianceControl> controls) {
        Map<Integer, ComplianceControl> controlsByNumber = new TreeMap<>();
        // File each control under its number; the tree map keeps the numbers sorted.
        for (ComplianceControl control : controls) {
            controlsByNumber.put(control.getNumber(), control);
        }
        return new ArrayList<>(controlsByNumber.values());
    }

    /**
     * Purpose:
     * Lists the IDs of the controls a policy backs, sorted by their text form.
     *
     * Bigger picture:
     * Fills {@link CompliancePolicyDetailResponse#controlIds()}, the list an edit screen
     * sends back with its next update. The text order is the order PostgreSQL gives UUIDs
     * (Java's {@link UUID#compareTo} compares signed numbers and differs), so a client that
     * sorts the same way sees an unchanged set as an unchanged list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param controls the controls of the policy
     * @return the control IDs, sorted; empty when the policy backs none
     */
    private static List<UUID> listControlsInTheOrderTheDatabaseSorts(Collection<ComplianceControl> controls) {
        Map<String, UUID> controlsByText = new TreeMap<>();
        // File each control under the text of its ID; the tree map keeps the texts sorted.
        for (ComplianceControl control : controls) {
            controlsByText.put(control.getId().toString(), control.getId());
        }
        return new ArrayList<>(controlsByText.values());
    }
}
