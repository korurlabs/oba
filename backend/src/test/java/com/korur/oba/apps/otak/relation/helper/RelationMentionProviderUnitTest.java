package com.korur.oba.apps.otak.relation.helper;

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
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.relation.constant.RelationConstant;
import com.korur.oba.apps.otak.relation.entity.Relation;
import com.korur.oba.apps.otak.relation.service.RelationQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins who may find and read relations through a mention, and what a relation target looks like.
 *
 * Bigger picture:
 * A relation name tells who the organization works with, so a guest, a non-member and a member without
 * Otak access must get no relation, no relation may leak across organizations, and a search text must
 * never reach a log.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Relations as mention targets")
class RelationMentionProviderUnitTest {

    // The organization whose relations every test reads.
    private final UUID orgId = UUID.randomUUID();

    // The user who searches or reads in most tests.
    private final UUID userId = UUID.randomUUID();

    @Mock
    private RelationQueryService relationQueryService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private LoggingService loggingService;

    private RelationMentionProvider provider;

    @BeforeEach
    void setUp() {
        provider = new RelationMentionProvider(relationQueryService, appAccessQueryService,
                organizationMemberQueryService, loggingService);
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("The provider finds relations")
        void always_returnsRelation() {
            // Arrange: nothing to prepare.

            // Act: the provider is asked which kind of target it finds.
            MentionEntityType type = provider.type();

            // Assert: it answers relations.
            assertThat(type).isEqualTo(MentionEntityType.RELATION);
        }
    }

    @Nested
    @DisplayName("search relations as mention targets")
    class Search {

        @Test
        @DisplayName("A reader gets each relation labelled with its name and linked to its page, in the order read")
        void rows_becomeTargetsWithNameLabelAndRelationsPath() {
            // Arrange: the user may open Otak and the organization has two matching relations.
            givenOtakReader();
            Relation first = aRelation("Acme");
            Relation second = aRelation("Acme Two");
            when(relationQueryService.searchByName(orgId, "acm", 10)).thenReturn(List.of(first, second));

            // Act: the picker searches for "acm" with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acm", 10);

            // Assert: each target carries type, id, name and the relation page, in the order read.
            assertThat(targets).containsExactly(
                    new MentionTargetSummary(MentionEntityType.RELATION, first.getId(), "Acme",
                            "/relations/" + first.getId()),
                    new MentionTargetSummary(MentionEntityType.RELATION, second.getId(), "Acme Two",
                            "/relations/" + second.getId()));
        }

        @Test
        @DisplayName("A guest, a non-member or a member without Otak access gets nothing and no relation is read")
        void guestOrNoOtakAccess_returnsEmptyWithoutReadingRelations() {
            // Arrange: the access check refuses the user.
            when(appAccessQueryService.hasAppAccess(orgId, userId, App.OTAK)).thenReturn(false);

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acm", 10);

            // Assert: nothing comes back and no relation was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(relationQueryService);
        }

        @Test
        @DisplayName("An amount below one returns nothing and reads nothing")
        void amountZero_returnsEmptyWithoutAnyRead() {
            // Arrange: no target is wanted.

            // Act: the picker searches with room for no target.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acm", 0);

            // Assert: nothing comes back and neither access nor relations were read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(relationQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("An amount above the mention maximum reads at most the maximum")
        void amountAboveCap_readsAtMostTheCap() {
            // Arrange: a reader and an amount far above the cap.
            givenOtakReader();
            when(relationQueryService.searchByName(orgId, "acm", RelationConstant.MENTION_SEARCH_MAX_AMOUNT))
                    .thenReturn(List.of());

            // Act: the picker asks for a thousand targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "acm", 1000);

            // Assert: only the capped amount was asked of the query service.
            assertThat(targets).isEmpty();
            verify(relationQueryService).searchByName(orgId, "acm", RelationConstant.MENTION_SEARCH_MAX_AMOUNT);
        }

        @Test
        @DisplayName("A missing user gets nothing and no relation is read")
        void noUser_returnsEmptyWithoutReadingRelations() {
            // Arrange: no user is given.

            // Act: the picker searches without a user.
            List<MentionTargetSummary> targets = provider.search(null, orgId, "acm", 10);

            // Assert: nothing comes back and nothing was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(relationQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("No log line carries the search text or a relation name")
        void logLines_neverCarryTheSearchTextOrNames() {
            // Arrange: a reader and a relation whose name differs from the search text.
            givenOtakReader();
            when(relationQueryService.searchByName(orgId, "zorbquill", 5))
                    .thenReturn(List.of(aRelation("Secret Customer")));

            // Act: the picker searches for a distinctive text.
            provider.search(aUser(), orgId, "zorbquill", 5);

            // Assert: every value given to the logger, lowercased, lacks the text and the name.
            List<String> loggedValues = collectLoggedValues();
            assertThat(loggedValues).isNotEmpty();
            for (String loggedValue : loggedValues) {
                assertThat(loggedValue).doesNotContain("zorbquill", "secret customer");
            }
        }
    }

    @Nested
    @DisplayName("resolve mentioned relations")
    class ResolveReadable {

        @Test
        @DisplayName("A reader resolves only the requested relations the organization has")
        void reader_resolvesRequestedIdsPresentInTheOrganization() {
            // Arrange: a reader, one relation of the organization and one id the query leaves out.
            givenOtakReader();
            UUID ownId = UUID.randomUUID();
            UUID foreignId = UUID.randomUUID();
            List<UUID> ids = List.of(ownId, foreignId);
            when(relationQueryService.getNames(orgId, ids)).thenReturn(Map.of(ownId, "Acme"));

            // Act: both ids are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, ids);

            // Assert: only the relation of the organization resolves, with name and page.
            assertThat(targets).containsOnlyKeys(ownId);
            assertThat(targets.get(ownId)).isEqualTo(new MentionTargetSummary(MentionEntityType.RELATION, ownId,
                    "Acme", "/relations/" + ownId));
        }

        @Test
        @DisplayName("A name the query returns for an id nobody asked for is never turned into a target")
        void unrequestedName_isIgnored() {
            // Arrange: the query answers a name for an id that was not requested.
            givenOtakReader();
            UUID askedId = UUID.randomUUID();
            UUID otherId = UUID.randomUUID();
            List<UUID> ids = List.of(askedId);
            when(relationQueryService.getNames(orgId, ids))
                    .thenReturn(Map.of(askedId, "Acme", otherId, "Other"));

            // Act: one id is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, ids);

            // Assert: only the asked id resolves.
            assertThat(targets).containsOnlyKeys(askedId);
        }

        @Test
        @DisplayName("A user without Otak access resolves nothing and no relation is read")
        void noOtakAccess_resolvesNothingWithoutReadingRelations() {
            // Arrange: the access check refuses the user.
            when(appAccessQueryService.hasAppAccess(orgId, userId, App.OTAK)).thenReturn(false);

            // Act: a relation is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId,
                    List.of(UUID.randomUUID()));

            // Assert: nothing resolves and no relation was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(relationQueryService);
        }

        @Test
        @DisplayName("No ids read nothing")
        void emptyIds_readsNothing() {
            // Arrange: no ids are asked for.

            // Act: nothing is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, List.of());

            // Assert: nothing resolves and no relation was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(relationQueryService);
        }
    }

    @Nested
    @DisplayName("filter the users who may read a relation mention")
    class FilterReaders {

        @Test
        @DisplayName("Users who are readers by role and have Otak access are kept, in the given order")
        void usersInBothSets_areKeptInGivenOrder() {
            // Arrange: three users, the first two are readers with Otak access, the third has neither.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            UUID third = UUID.randomUUID();
            UUID relationId = UUID.randomUUID();
            List<UUID> userIds = List.of(second, third, first);
            givenRelationExists(relationId);
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId,
                    RelationConstant.MENTION_READER_ROLES)).thenReturn(Set.of(first, second));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.OTAK, userIds))
                    .thenReturn(Set.of(first, second));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, relationId, userIds);

            // Assert: the two readers come back in the given order.
            assertThat(new ArrayList<UUID>(readers)).containsExactly(second, first);
        }

        @Test
        @DisplayName("Only owners, admins and members are asked for, never guests")
        void readerRoles_areOwnerAdminAndMember() {
            // Arrange: a relation that exists and one user.
            UUID relationId = UUID.randomUUID();
            UUID user = UUID.randomUUID();
            givenRelationExists(relationId);
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId,
                    Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN,
                            OrganizationMemberRole.MEMBER))).thenReturn(Set.of(user));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.OTAK, List.of(user)))
                    .thenReturn(Set.of(user));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, relationId, List.of(user));

            // Assert: the user is a reader, and the reader roles named exactly those three roles.
            assertThat(readers).containsExactly(user);
        }

        @Test
        @DisplayName("A user with Otak access but an inactive account or organization role is dropped")
        void userWithAccessButInactiveAccount_isDropped() {
            // Arrange: both users hold a grant, but the active-member query lacks the second.
            UUID active = UUID.randomUUID();
            UUID inactive = UUID.randomUUID();
            UUID relationId = UUID.randomUUID();
            List<UUID> userIds = List.of(active, inactive);
            givenRelationExists(relationId);
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId,
                    RelationConstant.MENTION_READER_ROLES)).thenReturn(Set.of(active));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.OTAK, userIds))
                    .thenReturn(new LinkedHashSet<UUID>(userIds));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, relationId, userIds);

            // Assert: only the active user stays.
            assertThat(readers).containsExactly(active);
        }

        @Test
        @DisplayName("An active member without an Otak grant is dropped")
        void activeMemberWithoutGrant_isDropped() {
            // Arrange: both users are active members, but only the first has a grant.
            UUID granted = UUID.randomUUID();
            UUID withoutGrant = UUID.randomUUID();
            UUID relationId = UUID.randomUUID();
            List<UUID> userIds = List.of(granted, withoutGrant);
            givenRelationExists(relationId);
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId,
                    RelationConstant.MENTION_READER_ROLES)).thenReturn(new LinkedHashSet<UUID>(userIds));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.OTAK, userIds))
                    .thenReturn(Set.of(granted));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, relationId, userIds);

            // Assert: only the user with the grant stays.
            assertThat(readers).containsExactly(granted);
        }

        @Test
        @DisplayName("A relation the organization does not have has no readers and no member is read")
        void relationAbsentInOrganization_returnsEmptyWithoutMemberReads() {
            // Arrange: the relation is deleted, unknown or of another organization.
            UUID relationId = UUID.randomUUID();
            when(relationQueryService.getNames(orgId, List.of(relationId))).thenReturn(Map.of());

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, relationId, List.of(UUID.randomUUID()));

            // Assert: no reader, and neither members nor grants were read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(organizationMemberQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("No users read nothing")
        void emptyUserIds_readsNothing() {
            // Arrange: no users are given.

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, UUID.randomUUID(), List.<UUID>of());

            // Assert: no reader and nothing was read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(relationQueryService, organizationMemberQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A missing relation id returns no readers and reads nothing")
        void nullEntityId_returnsEmptyWithoutReads() {
            // Arrange: a user list and no relation id.
            Collection<UUID> userIds = List.of(UUID.randomUUID());

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, null, userIds);

            // Assert: no reader and nothing was read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(relationQueryService, organizationMemberQueryService, appAccessQueryService);
        }
    }

    private User aUser() {
        return User.builder().id(userId).build();
    }

    private Relation aRelation(String name) {
        return Relation.builder().id(UUID.randomUUID()).name(name).build();
    }

    // Makes the user someone who may open Otak in the organization.
    private void givenOtakReader() {
        when(appAccessQueryService.hasAppAccess(orgId, userId, App.OTAK)).thenReturn(true);
    }

    // Makes the relation exist in the organization.
    private void givenRelationExists(UUID relationId) {
        when(relationQueryService.getNames(orgId, List.of(relationId))).thenReturn(Map.of(relationId, "Acme"));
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
