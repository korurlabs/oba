package com.korur.oba.apps.kaya.identity.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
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
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The lookup of the reviewers whose plan feedback a session may receive: only people count, and an id
 * with no live user is left out rather than failing the whole delivery.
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

    private static User user(UserKind kind) {
        return User.builder().id(UUID.randomUUID()).kind(kind).build();
    }
}
