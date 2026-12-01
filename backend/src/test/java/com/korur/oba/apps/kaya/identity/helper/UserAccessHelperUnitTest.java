package com.korur.oba.apps.kaya.identity.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.apps.kaya.identity.mock_data.IdentityMocks;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserAccessHelperUnitTest {

    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LoggingService loggingService;

    private UserAccessHelper helper;
    private Organization organization;
    private User actor;
    private UUID otherUserId;

    @BeforeEach
    void setUp() {
        helper = new UserAccessHelper(organizationAccessQueryService, userQueryService, loggingService);
        organization = IdentityMocks.organization(OrganizationStatus.ACTIVE);
        actor = IdentityMocks.user("ada@example.com");
        otherUserId = UUID.randomUUID();
    }

    private void actorHasRole(OrganizationMemberRole role) {
        OrganizationMember member = IdentityMocks.member(organization, actor, role, OrganizationMemberStatus.ACTIVE);
        when(organizationAccessQueryService.verifyTenantAccess(actor, organization.getId())).thenReturn(member);
    }

    @Test
    void requireAdminOrSelf_actorIsTheTarget_passesWithoutLookingUpTheRole() {
        assertDoesNotThrow(() -> helper.requireAdminOrSelf(actor, organization.getId(), actor.getId()));

        verifyNoInteractions(organizationAccessQueryService);
    }

    @Test
    void requireAdminOrSelf_adminOnAnotherUser_passes() {
        actorHasRole(OrganizationMemberRole.ADMIN);

        assertDoesNotThrow(() -> helper.requireAdminOrSelf(actor, organization.getId(), otherUserId));
    }

    @Test
    void requireAdminOrSelf_ownerOnAnotherUser_passes() {
        actorHasRole(OrganizationMemberRole.OWNER);

        assertDoesNotThrow(() -> helper.requireAdminOrSelf(actor, organization.getId(), otherUserId));
    }

    @Test
    void requireAdminOrSelf_memberOnAnotherUser_throwsForbiddenWithRolesAndUserId() {
        actorHasRole(OrganizationMemberRole.MEMBER);

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> helper.requireAdminOrSelf(actor, organization.getId(), otherUserId));

        assertEquals("GEN_SEC_003", exception.getErrorCode());
        assertEquals("ADMIN", exception.getErrorValues().get("requiredRole"));
        assertEquals("MEMBER", exception.getErrorValues().get("actualRole"));
        assertEquals(otherUserId.toString(), exception.getErrorValues().get("userId"));
    }

    private UUID agentOwnedBy(UUID ownerUserId) {
        UUID agentId = UUID.randomUUID();
        User agent = User.builder().id(agentId)
                .agentDetail(UserAgentDetail.builder().organizationId(organization.getId()).ownerUserId(ownerUserId)
                        .build())
                .build();
        when(userQueryService.findAgent(organization.getId(), agentId)).thenReturn(Optional.of(agent));
        return agentId;
    }

    @Test
    void requireAdminOrAgentOwner_actorOwnsOneOfTheAgents_passesWithoutLookingUpTheRole() {
        UUID othersAgent = agentOwnedBy(otherUserId);
        UUID actorsAgent = agentOwnedBy(actor.getId());

        assertDoesNotThrow(() -> helper.requireAdminOrAgentOwner(actor, organization.getId(),
                List.of(othersAgent, actorsAgent)));

        verifyNoInteractions(organizationAccessQueryService);
    }

    @Test
    void requireAdminOrAgentOwner_adminOwningNoAgent_passes() {
        UUID othersAgent = agentOwnedBy(otherUserId);
        actorHasRole(OrganizationMemberRole.ADMIN);

        assertDoesNotThrow(() -> helper.requireAdminOrAgentOwner(actor, organization.getId(), List.of(othersAgent)));
    }

    @Test
    void requireAdminOrAgentOwner_ownerWithNoAgents_passes() {
        actorHasRole(OrganizationMemberRole.OWNER);

        assertDoesNotThrow(() -> helper.requireAdminOrAgentOwner(actor, organization.getId(), List.of()));
    }

    @Test
    void requireAdminOrAgentOwner_memberOwningNoAgent_throwsForbiddenWithRoles() {
        UUID othersAgent = agentOwnedBy(otherUserId);
        actorHasRole(OrganizationMemberRole.MEMBER);

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> helper.requireAdminOrAgentOwner(actor, organization.getId(), List.of(othersAgent)));

        assertEquals("GEN_SEC_003", exception.getErrorCode());
        assertEquals("ADMIN", exception.getErrorValues().get("requiredRole"));
        assertEquals("MEMBER", exception.getErrorValues().get("actualRole"));
    }

    @Test
    void requireAdminOrAgentOwner_agentOfAnotherOrganizationOrGone_ownsNothingHere() {
        UUID unknownAgent = UUID.randomUUID();
        when(userQueryService.findAgent(organization.getId(), unknownAgent)).thenReturn(Optional.empty());
        actorHasRole(OrganizationMemberRole.MEMBER);

        assertThrows(ForbiddenException.class,
                () -> helper.requireAdminOrAgentOwner(actor, organization.getId(), List.of(unknownAgent)));
    }
}
