package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.helper.CompliancePolicyMentionProviderLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.provider.MentionProvider;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Finds the compliance policies of one organization as mention targets, labelled with the policy key
 * and title and linked to the policy page under Kazan.
 *
 * Bigger picture:
 * A policy title can reveal how the organization handles its risks, so this provider checks access
 * itself, as the policy endpoints do: only an active member, admin or owner with Kazan access gets
 * search or resolve results or counts as a reader, and anyone else costs no policy query. A guest
 * never sees a policy title through a mention. Every policy read is scoped to the organization, and a
 * deleted, unknown or unreadable policy is left out, never thrown for.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class CompliancePolicyMentionProvider implements MentionProvider {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePolicyMentionProvider.class);

    // The lowest organization role that may read compliance policies, the role of the policy endpoints.
    private static final OrganizationMemberRole POLICY_READER_ROLE = OrganizationMemberRole.MEMBER;

    // Every organization role at or above the policy reader role, for reading the readers in one query.
    private static final Set<OrganizationMemberRole> POLICY_READER_ROLES = Set.of(OrganizationMemberRole.MEMBER,
            OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER);

    // The policy page inside Kazan; the policy key follows it.
    private static final String POLICY_PATH_PREFIX = "/compliance/policies/";

    private static final String LABEL_SEPARATOR = " ";

    private final CompliancePolicyQueryService compliancePolicyQueryService;

    private final OrganizationMemberQueryService organizationMemberQueryService;

    private final AppAccessQueryService appAccessQueryService;

    private final LoggingService loggingService;

    /** {@inheritDoc} */
    @Override
    public MentionEntityType type() {
        return MentionEntityType.COMPLIANCE_POLICY;
    }

    /** {@inheritDoc} Empty for a user who may not read policies; the search text is never logged. */
    @Override
    public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
        // Record what was asked; the search text is left out because it may hold a name.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.TARGETS_SEARCHING, amount);
        // Find out whether the user's membership, role and Kazan access open compliance policies.
        boolean policyReader = isPolicyReader(orgId, user);
        // Read the matching policies in policy order, unless the user may not read them or none is wanted.
        List<CompliancePolicy> readablePolicies = findReadablePolicies(orgId, search, amount, policyReader);
        // Describe every policy as a mention target with its key, title and page.
        List<MentionTargetSummary> policyTargets = buildPolicyTargets(readablePolicies);
        // Record how many targets the picker gets.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.TARGETS_SEARCHED, policyTargets.size());
        return policyTargets;
    }

    /** {@inheritDoc} Empty for a user who may not read policies. */
    @Override
    public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
        // Record how many policies were asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.TARGETS_RESOLVING, ids.size());
        // Find out whether the user's membership, role and Kazan access open compliance policies.
        boolean policyReader = isPolicyReader(orgId, user);
        // Read the asked policies of the organization, unless the user may not read them or none was asked.
        List<CompliancePolicy> requestedPolicies = findRequestedPolicies(orgId, ids, policyReader);
        // Describe every policy as a mention target with its key, title and page.
        List<MentionTargetSummary> policyTargets = buildPolicyTargets(requestedPolicies);
        // Keep only the policies that were asked for; any other id has no target.
        Map<UUID, MentionTargetSummary> requestedTargets = selectRequestedTargets(policyTargets, ids);
        // Record how many of the asked policies resolved.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.TARGETS_RESOLVED, ids.size(), requestedTargets.size());
        return requestedTargets;
    }

    /** {@inheritDoc} Readers are active members, admins and owners with Kazan access, never a guest. */
    @Override
    public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        // Record which policy's mention is checked and for how many users.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.READERS_FILTERING, entityId, userIds.size());
        // Find out whether the mentioned policy still exists in the organization, unless no user is to be checked.
        boolean policyFound = isMentionedPolicyFound(orgId, entityId, userIds);
        // Keep the given users who hold a reader role and may open Kazan, in the given order.
        Set<UUID> readers = findReaders(orgId, userIds, policyFound);
        // Record how many of the given users may read the mention.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.READERS_FILTERED, entityId, userIds.size(),
                readers.size());
        return readers;
    }

    /**
     * True for an active member with at least the member role and Kazan access. The access check takes
     * ids, because this provider runs outside a transaction and the membership's organization is lazy.
     */
    private boolean isPolicyReader(UUID orgId, User user) {
        UUID userId = null;
        // A call for no user has no id to check.
        if (user != null) {
            userId = user.getId();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.READER_CHECKING, userId);
        OrganizationMember membership = null;
        // Only a known user can hold a membership.
        if (userId != null) {
            membership = organizationMemberQueryService.findMember(orgId, userId).orElse(null);
        }
        boolean policyReader = false;
        // Only an active membership with at least the member role may open Kazan's policies.
        if (membership != null
                && membership.getStatus() == OrganizationMemberStatus.ACTIVE
                && membership.getRole().isAtLeast(POLICY_READER_ROLE)) {
            policyReader = appAccessQueryService.hasAppAccess(orgId, userId, App.KAZAN);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.READER_CHECKED, userId, policyReader);
        return policyReader;
    }

    /** Reads the first amount matching policies in policy order; a non-reader or amount below 1 reads nothing. */
    private List<CompliancePolicy> findReadablePolicies(UUID orgId, String search, int amount,
                                                        boolean policyReader) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.POLICIES_FINDING, amount);
        List<CompliancePolicy> readablePolicies = List.of();
        // Only a reader who wants at least one target costs a query.
        if (policyReader && amount >= 1) {
            readablePolicies = compliancePolicyQueryService.searchEntities(orgId, search, amount);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.POLICIES_FOUND, readablePolicies.size());
        return readablePolicies;
    }

    /** Reads the asked policies of the organization; a non-reader or an empty request reads nothing. */
    private List<CompliancePolicy> findRequestedPolicies(UUID orgId, Collection<UUID> ids, boolean policyReader) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.POLICIES_FINDING, ids.size());
        List<CompliancePolicy> requestedPolicies = List.of();
        // Only a reader who asks for at least one policy costs a query.
        if (policyReader && !ids.isEmpty()) {
            requestedPolicies = compliancePolicyQueryService.getEntitiesByIds(orgId, ids);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.POLICIES_FOUND, requestedPolicies.size());
        return requestedPolicies;
    }

    /** True when the mentioned policy exists in the organization; without users to check nothing is read. */
    private boolean isMentionedPolicyFound(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.MENTIONED_POLICY_FINDING, entityId, userIds.size());
        boolean policyFound = false;
        // Only a mention with users to check costs a query.
        if (!userIds.isEmpty()) {
            policyFound = !compliancePolicyQueryService.getEntitiesByIds(orgId, List.of(entityId)).isEmpty();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.MENTIONED_POLICY_FOUND, entityId, policyFound);
        return policyFound;
    }

    /**
     * Picks the given users who are active with a reader role and may open Kazan, in the given order.
     * A mention of a policy that was not found has no readers and costs no member or access query.
     */
    private Set<UUID> findReaders(UUID orgId, Collection<UUID> userIds, boolean policyFound) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.READERS_FINDING, userIds.size(), policyFound);
        Set<UUID> readers = new LinkedHashSet<>();
        // A mention of a policy that is gone has no readers to look up.
        if (!policyFound) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                    CompliancePolicyMentionProviderLogConstant.READERS_FOUND, readers.size());
            return readers;
        }
        Set<UUID> readerRoleUsers =
                organizationMemberQueryService.findActiveUserIdsByRoles(orgId, POLICY_READER_ROLES);
        Set<UUID> kazanUsers = appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, userIds);
        // Keep each given user found among both the reader roles and the Kazan users, in the given order.
        for (UUID userId : userIds) {
            if (readerRoleUsers.contains(userId) && kazanUsers.contains(userId)) {
                readers.add(userId);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.READERS_FOUND, readers.size());
        return readers;
    }

    /** Describes each policy as a mention target in the order read: key and title, and the policy page. */
    private List<MentionTargetSummary> buildPolicyTargets(List<CompliancePolicy> policies) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.POLICY_TARGETS_BUILDING, policies.size());
        List<MentionTargetSummary> policyTargets = new ArrayList<>();
        // Describe every policy, keeping the order of the query.
        for (CompliancePolicy policy : policies) {
            String label = policy.getKey() + LABEL_SEPARATOR + policy.getTitle();
            String path = POLICY_PATH_PREFIX + policy.getKey();
            policyTargets.add(new MentionTargetSummary(MentionEntityType.COMPLIANCE_POLICY, policy.getId(), label,
                    path));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.POLICY_TARGETS_BUILT, policyTargets.size());
        return policyTargets;
    }

    /** Picks the targets whose policy was asked for, by policy id; an asked id without a target stays out. */
    private Map<UUID, MentionTargetSummary> selectRequestedTargets(List<MentionTargetSummary> policyTargets,
                                                                   Collection<UUID> ids) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.REQUESTED_TARGETS_SELECTING, policyTargets.size(),
                ids.size());
        Set<UUID> requestedPolicies = new HashSet<>(ids);
        Map<UUID, MentionTargetSummary> requestedTargets = new HashMap<>();
        // Keep every policy target that was asked for, by its policy id.
        for (MentionTargetSummary target : policyTargets) {
            if (requestedPolicies.contains(target.id())) {
                requestedTargets.put(target.id(), target);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                CompliancePolicyMentionProviderLogConstant.REQUESTED_TARGETS_SELECTED, requestedTargets.size());
        return requestedTargets;
    }
}
