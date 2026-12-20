package com.korur.oba.apps.kaya.identity.service.impl;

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
 * with no live user is left out rather than failing the whole delivery. The names on history keep a
 * person who left.
 */
@ExtendWith(MockitoExtension.class)
class KayaUserQueryServiceImplUnitTest {

    @Mock
    private UserQueryService userQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private LoggingService loggingService;

    private KayaUserQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new KayaUserQueryServiceImpl(userQueryService, organizationMemberQueryService, loggingService);
    }

    @Test
    void getHumanEntitiesByIds_personAgentAndUnknownId_returnsOnlyThePerson() {
        User person = user(UserKind.HUMAN);
        User agent = user(UserKind.AGENT);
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

    @Nested
    @DisplayName("getKinds")
    class GetKinds {

        @Test
        @DisplayName("names each live user as a person or an agent and leaves an unknown id out")
        void personAgentAndUnknownId_returnsTheKindOfEachLiveUser() {
            // Arrange
            User person = user(UserKind.HUMAN);
            User agent = user(UserKind.AGENT);
            List<UUID> ids = List.of(person.getId(), agent.getId(), UUID.randomUUID());
            when(userQueryService.getUserEntitiesByIds(ids)).thenReturn(List.of(person, agent));

            // Act
            Map<UUID, UserKind> kinds = service.getKinds(ids);

            // Assert
            assertEquals(Map.of(person.getId(), UserKind.HUMAN, agent.getId(), UserKind.AGENT), kinds);
        }

        @Test
        @DisplayName("asks nothing for an empty page")
        void noIds_returnsEmptyWithoutQuerying() {
            // Act and Assert
            assertTrue(service.getKinds(List.of()).isEmpty());
            verifyNoInteractions(userQueryService);
        }
    }

    private static User user(UserKind kind) {
        return User.builder().id(UUID.randomUUID()).kind(kind).build();
    }
}
