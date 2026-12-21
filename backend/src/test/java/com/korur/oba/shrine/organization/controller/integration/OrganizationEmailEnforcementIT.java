package com.korur.oba.shrine.organization.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.invitation.entity.Invitation;
import com.korur.oba.shrine.invitation.enums.InvitationStatus;
import com.korur.oba.shrine.invitation.repository.InvitationRepository;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.AbstractTenantIT;

/**
 * The e-mail policy of an organization on every path into a membership or up a role, against the real
 * schema: invitation create, invitation accept, role change and restore. A refusal is a 422 that changes
 * nothing, a lowering is never refused, and an organization without domains behaves as before.
 * The members of a tenant sit on a generated domain, so a policy that lists only korur.com makes them outsiders.
 */
class OrganizationEmailEnforcementIT extends AbstractTenantIT {

    @Autowired
    private InvitationRepository invitationRepository;

    private void setPolicy(Tenant tenant, String guestPolicy, String... domains) throws Exception {
        StringBuilder list = new StringBuilder();
        for (String domain : domains) {
            if (list.length() > 0) {
                list.append(',');
            }
            list.append('"').append(domain).append('"');
        }
        mockMvc.perform(in(tenant, put("/organizations/" + tenant.id() + "/email-policy"),
                jwtOf(tenant.owner().getUser()),
                "{\"allowedDomains\":[" + list + "],\"guestPolicy\":\"" + guestPolicy + "\"}"))
                .andExpect(status().isOk());
    }

    private ResultActions invite(Tenant tenant, String email, OrganizationMemberRole role) throws Exception {
        return mockMvc.perform(in(tenant, post("/invitations"), jwtOf(tenant.admin().getUser()),
                "{\"email\":\"" + email + "\",\"role\":\"" + role.name() + "\"}"));
    }

    private ResultActions changeRole(Tenant tenant, User target, OrganizationMemberRole role) throws Exception {
        return mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/members/" + target.getId() + "/role"),
                jwtOf(tenant.owner().getUser()), "{\"role\":\"" + role.name() + "\"}"));
    }

    private void removeMember(Tenant tenant, User target) throws Exception {
        mockMvc.perform(in(tenant, delete("/organizations/" + tenant.id() + "/members/" + target.getId()),
                jwtOf(tenant.owner().getUser()), null))
                .andExpect(status().is2xxSuccessful());
    }

    private ResultActions restore(Tenant tenant, User target) throws Exception {
        return mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/members/" + target.getId() + "/restore"),
                jwtOf(tenant.owner().getUser()), null));
    }

    private Invitation pendingInvitation(Tenant tenant, String email, OrganizationMemberRole role) {
        return invitationRepository.saveAndFlush(Invitation.builder()
                .organization(tenant.organization())
                .email(email)
                .role(role)
                .status(InvitationStatus.PENDING)
                .invitedBy(tenant.owner().getUser())
                .expiresAt(Instant.now().plus(7, ChronoUnit.DAYS))
                .build());
    }

    private ResultActions accept(User invitee, Invitation invitation) throws Exception {
        return mockMvc.perform(post("/users/me/invitations/decision").with(jwtOf(invitee))
                .contentType("application/json")
                .content("{\"invitationId\":\"" + invitation.getId() + "\",\"decision\":\"ACCEPT\"}"));
    }

    private String storedInvitationStatus(Invitation invitation) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM shrine.user_invitations WHERE id = ?",
                String.class, invitation.getId());
    }

    private long invitationRows(Tenant tenant, String email) {
        return count("SELECT count(*) FROM shrine.user_invitations WHERE organization_id = ?::uuid AND email = ?",
                tenant.id(), email);
    }

    private String storedRole(Tenant tenant, User user) {
        return jdbcTemplate.queryForObject("SELECT role::text FROM shrine.organization_members "
                + "WHERE organization_id = ?::uuid AND user_id = ?::uuid AND deleted = FALSE", String.class,
                tenant.id(), user.getId().toString());
    }

    private long liveMemberships(Tenant tenant, User user) {
        return count("SELECT count(*) FROM shrine.organization_members WHERE organization_id = ?::uuid "
                + "AND user_id = ?::uuid AND deleted = FALSE", tenant.id(), user.getId().toString());
    }

    @Test
    void inviteMemberOutsideDomains_answers422OrgVal004AndStoresNoInvitation() throws Exception {
        Tenant tenant = newTenant();
        setPolicy(tenant, "ANY_DOMAIN", "korur.com", "fepatex.nl");

        invite(tenant, "x@gmail.com", OrganizationMemberRole.MEMBER)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("ORG_VAL_004"));

        assertEquals(0L, invitationRows(tenant, "x@gmail.com"));
    }

    @Test
    void inviteMemberOnAllowedDomain_isSent() throws Exception {
        Tenant tenant = newTenant();
        setPolicy(tenant, "ANY_DOMAIN", "korur.com", "fepatex.nl");

        invite(tenant, "y@fepatex.nl", OrganizationMemberRole.MEMBER).andExpect(status().is2xxSuccessful());

        assertEquals(1L, invitationRows(tenant, "y@fepatex.nl"));
    }

    @Test
    void inviteGuestOutsideDomainsUnderAllowedDomains_answers422OrgVal005() throws Exception {
        Tenant tenant = newTenant();
        setPolicy(tenant, "ALLOWED_DOMAINS", "korur.com");

        invite(tenant, "g@gmail.com", OrganizationMemberRole.GUEST)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("ORG_VAL_005"));

        assertEquals(0L, invitationRows(tenant, "g@gmail.com"));
    }

    @Test
    void inviteGuestUnderNoGuests_answers422OrgVal006() throws Exception {
        Tenant tenant = newTenant();
        setPolicy(tenant, "NO_GUESTS", "korur.com");

        invite(tenant, "g@korur.com", OrganizationMemberRole.GUEST)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("ORG_VAL_006"));

        assertEquals(0L, invitationRows(tenant, "g@korur.com"));
    }

    @Test
    void acceptAfterThePolicyTightened_answers422OrgVal004AndTheInvitationStaysPending() throws Exception {
        Tenant tenant = newTenant();
        User invitee = createUser();
        Invitation invitation = pendingInvitation(tenant, invitee.getEmail(), OrganizationMemberRole.MEMBER);
        setPolicy(tenant, "ANY_DOMAIN", "korur.com");

        accept(invitee, invitation)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("ORG_VAL_004"));

        assertEquals("PENDING", storedInvitationStatus(invitation));
        assertEquals(0L, liveMemberships(tenant, invitee));
    }

    @Test
    void acceptGuestInvitationAfterNoGuests_answers422OrgVal006AndTheInvitationStaysPending() throws Exception {
        Tenant tenant = newTenant();
        User invitee = createUser();
        Invitation invitation = pendingInvitation(tenant, invitee.getEmail(), OrganizationMemberRole.GUEST);
        setPolicy(tenant, "NO_GUESTS", "korur.com");

        accept(invitee, invitation)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("ORG_VAL_006"));

        assertEquals("PENDING", storedInvitationStatus(invitation));
    }

    @Test
    void raiseOutsiderRole_answers422OrgVal004AndKeepsTheRole() throws Exception {
        Tenant tenant = newTenant();
        User member = tenant.member().getUser();
        setPolicy(tenant, "ANY_DOMAIN", "korur.com");

        changeRole(tenant, member, OrganizationMemberRole.ADMIN)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("ORG_VAL_004"));

        assertEquals("MEMBER", storedRole(tenant, member));
    }

    @Test
    void demoteOutsider_isAllowedUnderTheRule() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        setPolicy(tenant, "ANY_DOMAIN", "korur.com");

        changeRole(tenant, admin, OrganizationMemberRole.MEMBER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("MEMBER"));

        assertEquals("MEMBER", storedRole(tenant, admin));
    }

    @Test
    void restoreOutsiderRemovedBeforeTheRule_answers422OrgVal004AndStaysRemoved() throws Exception {
        Tenant tenant = newTenant();
        User leaver = tenant.member().getUser();
        removeMember(tenant, leaver);
        setPolicy(tenant, "ANY_DOMAIN", "korur.com");

        restore(tenant, leaver)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("ORG_VAL_004"));

        assertEquals(0L, liveMemberships(tenant, leaver));
    }

    @Test
    void organizationWithoutDomains_invitesRaisesAndRestoresAsBefore() throws Exception {
        Tenant tenant = newTenant();
        User member = tenant.member().getUser();
        User leaver = tenant.admin().getUser();
        removeMember(tenant, leaver);

        invite(tenant, "anyone@gmail.com", OrganizationMemberRole.MEMBER).andExpect(status().is2xxSuccessful());
        changeRole(tenant, member, OrganizationMemberRole.ADMIN).andExpect(status().isOk());
        restore(tenant, leaver).andExpect(status().isOk());

        assertEquals("ADMIN", storedRole(tenant, member));
        assertEquals(1L, liveMemberships(tenant, leaver));
    }
}
