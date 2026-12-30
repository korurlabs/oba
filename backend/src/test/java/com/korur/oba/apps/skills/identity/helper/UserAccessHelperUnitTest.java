package com.korur.oba.apps.skills.identity.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
import com.korur.oba.apps.skills.identity.mock_data.IdentityMocks;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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

    /**
     * An actor who owns one of two agents passes without the actor's role being looked up.
     */
    @Test
    void requireAdminOrAgentOwner_actorOwnsOneOfTheAgents_passesWithoutLookingUpTheRole() {
        UUID othersAgent = agentOwnedBy(otherUserId);
        UUID actorsAgent = agentOwnedBy(actor.getId());

        assertDoesNotThrow(() -> helper.requireAdminOrAgentOwner(actor, organization.getId(),
                List.of(othersAgent, actorsAgent)));

        verifyNoInteractions(organizationAccessQueryService);
    }

    /**
     * An ADMIN who owns none of the agents passes on the role.
     */
    @Test
    void requireAdminOrAgentOwner_adminOwningNoAgent_passes() {
        UUID othersAgent = agentOwnedBy(otherUserId);
        actorHasRole(OrganizationMemberRole.ADMIN);

        assertDoesNotThrow(() -> helper.requireAdminOrAgentOwner(actor, organization.getId(), List.of(othersAgent)));
    }

    /**
     * An organization OWNER passes when no agents are given, which leaves only the role check.
     */
    @Test
    void requireAdminOrAgentOwner_ownerWithNoAgents_passes() {
        actorHasRole(OrganizationMemberRole.OWNER);

        assertDoesNotThrow(() -> helper.requireAdminOrAgentOwner(actor, organization.getId(), List.of()));
    }

    /**
     * A MEMBER who owns none of the agents is refused with GEN_SEC_003, naming ADMIN as the required role and MEMBER as
     * the actual one.
     */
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

    /**
     * An agent that is not found in the organization, because it belongs to another organization or is gone, has no
     * owner here, so a MEMBER acting on it is refused.
     */
    @Test
    void requireAdminOrAgentOwner_agentOfAnotherOrganizationOrGone_ownsNothingHere() {
        UUID unknownAgent = UUID.randomUUID();
        when(userQueryService.findAgent(organization.getId(), unknownAgent)).thenReturn(Optional.empty());
        actorHasRole(OrganizationMemberRole.MEMBER);

        assertThrows(ForbiddenException.class,
                () -> helper.requireAdminOrAgentOwner(actor, organization.getId(), List.of(unknownAgent)));
    }

    private User agentOf(UUID ownerUserId) {
        return User.builder().id(UUID.randomUUID())
                .agentDetail(UserAgentDetail.builder().organizationId(organization.getId()).ownerUserId(ownerUserId)
                        .build())
                .build();
    }

    /**
     * Of the users the organization's agent lookup returns (the actor's agent, another person's agent, an agent without
     * an owner and a person), only the actor's agent is returned, without looking up the actor's role.
     */
    @Test
    void findOwnedAgentIds_agentsOfSeveralOwners_returnsOnlyTheActorsAgents() {
        User actorsAgent = agentOf(actor.getId());
        User othersAgent = agentOf(otherUserId);
        User agentWithoutOwner = agentOf(null);
        User person = IdentityMocks.user("grace@example.com");
        when(userQueryService.getAgentsOfOrganization(organization.getId()))
                .thenReturn(List.of(actorsAgent, othersAgent, agentWithoutOwner, person));

        Set<UUID> owned = helper.findOwnedAgentIds(actor, organization.getId());

        assertEquals(Set.of(actorsAgent.getId()), owned);
        verifyNoInteractions(organizationAccessQueryService);
    }

    /**
     * An actor who owns none of the organization's agents gets an empty set.
     */
    @Test
    void findOwnedAgentIds_actorOwnsNoAgent_returnsEmpty() {
        when(userQueryService.getAgentsOfOrganization(organization.getId())).thenReturn(List.of(agentOf(otherUserId)));

        assertTrue(helper.findOwnedAgentIds(actor, organization.getId()).isEmpty());
    }
}
