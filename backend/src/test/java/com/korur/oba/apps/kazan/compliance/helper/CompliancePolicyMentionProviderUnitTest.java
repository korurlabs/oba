package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins who may find and read compliance policies through a mention, and what a policy target looks like.
 *
 * Bigger picture:
 * A policy title can reveal how an organization handles its risks, so a guest, a disabled member, a
 * non-member and a member without Kazan access must get no policy, and a search text must never reach a log.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Compliance policies as mention targets")
class CompliancePolicyMentionProviderUnitTest {

    // The organization whose policies every test reads.
    private final UUID orgId = UUID.randomUUID();

    // The user who searches or reads in most tests.
    private final UUID userId = UUID.randomUUID();

    @Mock
    private CompliancePolicyQueryService compliancePolicyQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private LoggingService loggingService;

    private CompliancePolicyMentionProvider provider;

    @BeforeEach
    void setUp() {
        provider = new CompliancePolicyMentionProvider(compliancePolicyQueryService,
                organizationMemberQueryService, appAccessQueryService, loggingService);
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("The provider finds compliance policies")
        void always_returnsCompliancePolicy() {
            // Arrange: nothing to prepare.

            // Act: the provider is asked which kind of target it finds.
            MentionEntityType type = provider.type();

            // Assert: it answers compliance policies.
            assertThat(type).isEqualTo(MentionEntityType.COMPLIANCE_POLICY);
        }
    }

    @Nested
    @DisplayName("search compliance policies as mention targets")
    class Search {

        @Test
        @DisplayName("A member with Kazan access gets each policy labelled with key and title and linked to its page")
        void member_getsKeyTitleLabelAndPolicyPath() {
            // Arrange
            // The user is an active member with Kazan access, and the organization has one policy.
            givenReader(OrganizationMemberRole.MEMBER);
            CompliancePolicy policy = aPolicy("KPOL-01", "Access control");
            when(compliancePolicyQueryService.searchEntities(orgId, "acc", 10)).thenReturn(List.of(policy));

            // Act: the picker searches for "acc" with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acc", 10);

            // Assert: the target carries the type, the id, the key and title, and the policy page.
            assertThat(targets).containsExactly(new MentionTargetSummary(MentionEntityType.COMPLIANCE_POLICY,
                    policy.getId(), "KPOL-01 Access control", "/compliance/policies/KPOL-01"));
        }

        @Test
        @DisplayName("A guest gets nothing and no policy is read")
        void guest_getsNothingWithoutPolicyQuery() {
            // Arrange: the user is an active guest.
            when(organizationMemberQueryService.findMember(orgId, userId))
                    .thenReturn(Optional.of(aMembership(OrganizationMemberRole.GUEST,
                            OrganizationMemberStatus.ACTIVE)));

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acc", 10);

            // Assert: nothing comes back, and neither policies nor Kazan access were read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(compliancePolicyQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A disabled member gets nothing and no policy is read")
        void disabledMember_getsNothing() {
            // Arrange: the user is a disabled admin.
            when(organizationMemberQueryService.findMember(orgId, userId))
                    .thenReturn(Optional.of(aMembership(OrganizationMemberRole.ADMIN,
                            OrganizationMemberStatus.DISABLED)));

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acc", 10);

            // Assert: nothing comes back, and neither policies nor Kazan access were read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(compliancePolicyQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A user who is no member of the organization gets nothing")
        void nonMember_getsNothing() {
            // Arrange: the organization has no membership of the user.
            when(organizationMemberQueryService.findMember(orgId, userId)).thenReturn(Optional.empty());

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acc", 10);

            // Assert: nothing comes back, and neither policies nor Kazan access were read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(compliancePolicyQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A call for no user gets nothing and reads no membership")
        void nullUser_getsNothing() {
            // Arrange: nothing to prepare.

            // Act: the picker searches for no user.
            List<MentionTargetSummary> targets = provider.search(null, orgId, "acc", 10);

            // Assert: nothing comes back, and nothing was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(organizationMemberQueryService, compliancePolicyQueryService,
                    appAccessQueryService);
        }

        @Test
        @DisplayName("A member without Kazan access gets nothing and no policy is read")
        void noKazanAccess_getsNothing() {
            // Arrange: the user is an active member whose Kazan access is closed.
            when(organizationMemberQueryService.findMember(orgId, userId))
                    .thenReturn(Optional.of(aMembership(OrganizationMemberRole.MEMBER,
                            OrganizationMemberStatus.ACTIVE)));
            when(appAccessQueryService.hasAppAccess(orgId, userId, App.KAZAN)).thenReturn(false);

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acc", 10);

            // Assert: nothing comes back and no policy was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(compliancePolicyQueryService);
        }

        @Test
        @DisplayName("An amount below one reads no policies")
        void amountZero_readsNoPolicies() {
            // Arrange: the user is an active member with Kazan access.
            givenReader(OrganizationMemberRole.OWNER);

            // Act: the picker searches with room for zero targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acc", 0);

            // Assert: nothing comes back and no policy was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(compliancePolicyQueryService);
        }

        @Test
        @DisplayName("No log line carries the search text or a policy title")
        void logLines_neverCarryTheSearchText() {
            // Arrange: a reader and a policy whose title differs from the search text.
            givenReader(OrganizationMemberRole.MEMBER);
            when(compliancePolicyQueryService.searchEntities(orgId, "zorbquill", 5))
                    .thenReturn(List.of(aPolicy("KPOL-02", "Secret handling")));

            // Act: the picker searches for a distinctive text.
            provider.search(aUser(), orgId, "zorbquill", 5);

            // Assert: every value given to the logger is collected, lowercased.
            List<String> loggedValues = collectLoggedValues();
            // Something was logged, and no value holds the text or the title.
            assertThat(loggedValues).isNotEmpty();
            for (String loggedValue : loggedValues) {
                assertThat(loggedValue).doesNotContain("zorbquill", "secret handling");
            }
        }
    }

    @Nested
    @DisplayName("resolve mentioned compliance policies")
    class ResolveReadable {

        @Test
        @DisplayName("A member resolves the requested policies by id")
        void member_resolvesRequestedPolicies() {
            // Arrange: a reader and two policies of the organization.
            givenReader(OrganizationMemberRole.ADMIN);
            CompliancePolicy first = aPolicy("KPOL-01", "Access control");
            CompliancePolicy second = aPolicy("KPOL-02", "Backups");
            List<UUID> ids = List.of(first.getId(), second.getId());
            when(compliancePolicyQueryService.getEntitiesByIds(orgId, ids)).thenReturn(List.of(first, second));

            // Act: the two policies are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, ids);

            // Assert: both ids resolve to a target with label and page.
            assertThat(targets).containsOnlyKeys(first.getId(), second.getId());
            assertThat(targets.get(first.getId()).label()).isEqualTo("KPOL-01 Access control");
            assertThat(targets.get(second.getId()).path()).isEqualTo("/compliance/policies/KPOL-02");
        }

        @Test
        @DisplayName("An id the organization does not have is absent from the answer")
        void idOfOtherOrganization_isAbsent() {
            // Arrange: a reader, one policy of the organization and one id the query leaves out.
            givenReader(OrganizationMemberRole.MEMBER);
            CompliancePolicy own = aPolicy("KPOL-01", "Access control");
            UUID foreignId = UUID.randomUUID();
            List<UUID> ids = List.of(own.getId(), foreignId);
            when(compliancePolicyQueryService.getEntitiesByIds(orgId, ids)).thenReturn(List.of(own));

            // Act: both ids are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, ids);

            // Assert: only the policy of the organization resolves.
            assertThat(targets).containsOnlyKeys(own.getId());
        }

        @Test
        @DisplayName("A guest resolves nothing and no policy is read")
        void guest_resolvesNothing() {
            // Arrange: the user is an active guest.
            when(organizationMemberQueryService.findMember(orgId, userId))
                    .thenReturn(Optional.of(aMembership(OrganizationMemberRole.GUEST,
                            OrganizationMemberStatus.ACTIVE)));

            // Act: a policy is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId,
                    List.of(UUID.randomUUID()));

            // Assert: nothing resolves and no policy was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(compliancePolicyQueryService);
        }

        @Test
        @DisplayName("No ids read no policies")
        void emptyIds_readsNothing() {
            // Arrange: the user is an active member with Kazan access.
            givenReader(OrganizationMemberRole.MEMBER);

            // Act: no policy is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, List.of());

            // Assert: nothing resolves and no policy was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(compliancePolicyQueryService);
        }
    }

    @Nested
    @DisplayName("filter the users who may read a policy mention")
    class FilterReaders {

        @Test
        @DisplayName("Members with Kazan access are kept, in the given order")
        void membersWithKazanAccess_areKeptInGivenOrder() {
            // Arrange
            // Three users in a given order: the first two are members with Kazan access, the third has neither.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            UUID third = UUID.randomUUID();
            UUID policyId = UUID.randomUUID();
            List<UUID> userIds = List.of(second, third, first);
            givenPolicyExists(policyId);
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId,
                    Set.of(OrganizationMemberRole.MEMBER, OrganizationMemberRole.ADMIN,
                            OrganizationMemberRole.OWNER))).thenReturn(Set.of(first, second));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, userIds))
                    .thenReturn(Set.of(first, second));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, policyId, userIds);

            // Assert: the two readers come back in the given order.
            assertThat(new ArrayList<UUID>(readers)).containsExactly(second, first);
        }

        @Test
        @DisplayName("A guest is dropped, because guests may not read policies")
        void guest_isDropped() {
            // Arrange: one guest and one member, both with Kazan access.
            UUID guest = UUID.randomUUID();
            UUID member = UUID.randomUUID();
            UUID policyId = UUID.randomUUID();
            List<UUID> userIds = List.of(guest, member);
            givenPolicyExists(policyId);
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId,
                    Set.of(OrganizationMemberRole.MEMBER, OrganizationMemberRole.ADMIN,
                            OrganizationMemberRole.OWNER))).thenReturn(Set.of(member));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, userIds))
                    .thenReturn(new LinkedHashSet<UUID>(userIds));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, policyId, userIds);

            // Assert: only the member stays.
            assertThat(readers).containsExactly(member);
        }

        @Test
        @DisplayName("A member without Kazan access is dropped")
        void userWithoutKazanAccess_isDropped() {
            // Arrange: a member who holds a reader role but has no Kazan access.
            UUID member = UUID.randomUUID();
            UUID policyId = UUID.randomUUID();
            List<UUID> userIds = List.of(member);
            givenPolicyExists(policyId);
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId,
                    Set.of(OrganizationMemberRole.MEMBER, OrganizationMemberRole.ADMIN,
                            OrganizationMemberRole.OWNER))).thenReturn(Set.of(member));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, userIds)).thenReturn(Set.of());

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, policyId, userIds);

            // Assert: nobody stays.
            assertThat(readers).isEmpty();
        }

        @Test
        @DisplayName("A policy the organization does not have has no readers and costs no member query")
        void unknownPolicy_returnsEmptyWithoutMemberQuery() {
            // Arrange: the organization has no such policy.
            UUID policyId = UUID.randomUUID();
            when(compliancePolicyQueryService.getEntitiesByIds(orgId, List.of(policyId))).thenReturn(List.of());

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, policyId, List.of(UUID.randomUUID()));

            // Assert: nobody stays and neither members nor Kazan access were read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(organizationMemberQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("No users to check read nothing")
        void emptyUserIds_readsNothing() {
            // Arrange: nothing to prepare.

            // Act: no user is filtered.
            Set<UUID> readers = provider.filterReaders(orgId, UUID.randomUUID(), List.of());

            // Assert: nobody stays and nothing was read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(compliancePolicyQueryService, organizationMemberQueryService,
                    appAccessQueryService);
        }
    }

    private User aUser() {
        return User.builder().id(userId).build();
    }

    private CompliancePolicy aPolicy(String key, String title) {
        return CompliancePolicy.builder().id(UUID.randomUUID()).organizationId(orgId).key(key).title(title)
                .build();
    }

    private OrganizationMember aMembership(OrganizationMemberRole role, OrganizationMemberStatus status) {
        return OrganizationMember.builder().role(role).status(status).build();
    }

    // Makes the user an active member of the given role who has Kazan access.
    private void givenReader(OrganizationMemberRole role) {
        when(organizationMemberQueryService.findMember(orgId, userId))
                .thenReturn(Optional.of(aMembership(role, OrganizationMemberStatus.ACTIVE)));
        when(appAccessQueryService.hasAppAccess(orgId, userId, App.KAZAN)).thenReturn(true);
    }

    // Makes the organization hold the policy with this id.
    private void givenPolicyExists(UUID policyId) {
        when(compliancePolicyQueryService.getEntitiesByIds(orgId, List.of(policyId)))
                .thenReturn(List.of(aPolicy("KPOL-01", "Access control")));
    }

    private List<String> collectLoggedValues() {
        List<String> loggedValues = new ArrayList<>();
        for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
            for (Object argument : invocation.getArguments()) {
                loggedValues.add(String.valueOf(argument).toLowerCase());
            }
        }
        return loggedValues;
    }
}
