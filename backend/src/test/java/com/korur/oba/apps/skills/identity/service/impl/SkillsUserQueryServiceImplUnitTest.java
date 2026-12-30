package com.korur.oba.apps.skills.identity.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * The lookup of the reviewers whose plan feedback a session may receive: only people count, and an id
 * with no live user is left out rather than failing the whole delivery. The names and kinds on history
 * keep a person who left.
 */
@ExtendWith(MockitoExtension.class)
class SkillsUserQueryServiceImplUnitTest {

    @Mock
    private UserQueryService userQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private LoggingService loggingService;

    private SkillsUserQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SkillsUserQueryServiceImpl(userQueryService, organizationMemberQueryService, loggingService);
    }

    @Test
    void getHumanEntitiesByIds_personAgentAndUnknownId_returnsOnlyThePerson() {
        User person = aUser(UserKind.HUMAN);
        User agent = aUser(UserKind.AGENT);
        UUID unknownId = UUID.randomUUID();
        List<UUID> ids = List.of(person.getId(), agent.getId(), unknownId);
        when(userQueryService.getUserEntitiesByIds(ids)).thenReturn(List.of(person, agent));

        Map<UUID, User> humans = service.getHumanEntitiesByIds(ids);

        assertEquals(1, humans.size());
        assertSame(person, humans.get(person.getId()));
    }

    @Test
    void getHumanEntitiesByIds_noIds_returnsEmptyWithoutQuerying() {
        assertTrue(service.getHumanEntitiesByIds(List.of()).isEmpty());

        verifyNoInteractions(userQueryService);
    }

    @Nested
    @DisplayName("Telling the people from the agents among the users a list names")
    class GetKinds {

        @Test
        @DisplayName("Each user is named a person or an agent, one that was deleted too, and an unknown id is left out")
        void personDeletedAgentAndUnknownId_returnsTheKindOfEachUser() {
            // Arrange: a page of one organization names a person, an agent that was deleted since, and an id with
            // no user.
            UUID organizationId = UUID.randomUUID();
            User person = aUser(UserKind.HUMAN);
            User deletedAgent = aUser(UserKind.AGENT);
            deletedAgent.setDeleted(true);
            List<UUID> ids = List.of(person.getId(), deletedAgent.getId(), UUID.randomUUID());
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, ids))
                    .thenReturn(List.of(person, deletedAgent));

            // Act: the kinds of the page's users are read.
            Map<UUID, UserKind> kinds = service.getKinds(organizationId, ids);

            // Assert: the person and the deleted agent have their kind, read through the lookup of the organization
            // that includes deleted rows; the unknown id has no entry.
            assertEquals(Map.of(person.getId(), UserKind.HUMAN, deletedAgent.getId(), UserKind.AGENT), kinds);
            verify(userQueryService).getUserEntitiesByIdsIncludingDeleted(organizationId, ids);
            verifyNoMoreInteractions(userQueryService);
        }

        @Test
        @DisplayName("A page without users asks nothing")
        void noIds_returnsEmptyWithoutQuerying() {
            // Arrange: a page that names no user.
            List<UUID> ids = List.of();

            // Act: the kinds of nobody are read.
            Map<UUID, UserKind> kinds = service.getKinds(UUID.randomUUID(), ids);

            // Assert: no kinds, and no user was read.
            assertTrue(kinds.isEmpty());
            verifyNoInteractions(userQueryService);
        }
    }

    @Nested
    @DisplayName("Showing whether the person behind a row is still a member of the organization")
    class GetMemberStatuses {

        @Test
        @DisplayName("The statuses are read from the memberships of the request's organization only")
        void users_readTheirStatusInTheRequestsOrganization() {
            // Arrange: an active and a disabled member; a removed member has no live membership and no entry.
            UUID organizationId = UUID.randomUUID();
            UUID activeMember = UUID.randomUUID();
            UUID disabledMember = UUID.randomUUID();
            UUID removedMember = UUID.randomUUID();
            List<UUID> userIds = List.of(activeMember, disabledMember, removedMember);
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, userIds)).thenReturn(Map.of(
                    activeMember, OrganizationMemberStatus.ACTIVE, disabledMember, OrganizationMemberStatus.DISABLED));

            // Act: the machine list asks whether its users are still members.
            Map<UUID, OrganizationMemberStatus> memberStatuses = service.getMemberStatuses(organizationId, userIds);

            // Assert: the statuses come from the request's organization, and the removed member has none.
            assertEquals(Map.of(activeMember, OrganizationMemberStatus.ACTIVE,
                    disabledMember, OrganizationMemberStatus.DISABLED), memberStatuses);
            verify(organizationMemberQueryService).findStatusesByUserIds(organizationId, userIds);
        }

    }

    @Nested
    @DisplayName("Naming the people behind history, including people who left")
    class GetDisplayNamesIncludingDeleted {

        @Test
        @DisplayName("A person who left keeps their name, next to a live person and without an unknown id")
        void deletedPerson_keepsTheName() {
            // Arrange: one person left the platform, one is still there, and one id names nobody.
            UUID organizationId = UUID.randomUUID();
            User deletedPerson = named("Ada", "Lovelace", "ada@example.com");
            deletedPerson.setDeleted(true);
            User livePerson = named("Grace", "Hopper", "grace@example.com");
            UUID unknownId = UUID.randomUUID();
            List<UUID> ids = List.of(deletedPerson.getId(), livePerson.getId(), unknownId);
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, ids))
                    .thenReturn(List.of(deletedPerson, livePerson));

            // Act
            Map<UUID, String> names = service.getDisplayNamesIncludingDeleted(organizationId, ids);

            // Assert: both people are named through the lookup of the organization that includes deleted rows.
            assertEquals(Map.of(deletedPerson.getId(), "Ada Lovelace", livePerson.getId(), "Grace Hopper"), names);
            verify(userQueryService).getUserEntitiesByIdsIncludingDeleted(organizationId, ids);
            verifyNoMoreInteractions(userQueryService);
        }

        @Test
        @DisplayName("A person without a name in the profile is named by the sign-in email")
        void personWithoutProfileName_isNamedByEmail() {
            // Arrange: a person imported before their first sign-in, deleted since.
            UUID organizationId = UUID.randomUUID();
            User imported = named(null, null, "imported@example.com");
            imported.setDeleted(true);
            List<UUID> ids = List.of(imported.getId());
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, ids)).thenReturn(List.of(imported));

            // Act
            Map<UUID, String> names = service.getDisplayNamesIncludingDeleted(organizationId, ids);

            // Assert
            assertEquals(Map.of(imported.getId(), "imported@example.com"), names);
        }
    }

    private static User named(String firstName, String lastName, String email) {
        UserProfile profile = UserProfile.builder().firstName(firstName).lastName(lastName).build();
        return User.builder().id(UUID.randomUUID()).email(email).profile(profile).build();
    }

    private static User aUser(UserKind kind) {
        return User.builder().id(UUID.randomUUID()).kind(kind).build();
    }
}
