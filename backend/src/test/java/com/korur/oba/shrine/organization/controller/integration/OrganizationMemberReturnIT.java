package com.korur.oba.shrine.organization.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.AbstractTenantIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * What a person can do after their membership came back, against the real schema: the updates run as statements of
 * their own, so only the stored row shows whether both directions fit together.
 */
class OrganizationMemberReturnIT extends AbstractTenantIT {

    private void changeMember(Tenant tenant, MockHttpServletRequestBuilder request, String body)
            throws Exception {
        mockMvc.perform(in(tenant, request, jwtOf(tenant.owner().getUser()), body)).andExpect(status().isOk());
    }

    private String path(Tenant tenant, User target, String suffix) {
        return "/organizations/" + tenant.id() + "/members/" + target.getId() + suffix;
    }

    private void remove(Tenant tenant, User target) throws Exception {
        changeMember(tenant, delete(path(tenant, target, "")), null);
    }

    private void restore(Tenant tenant, User target) throws Exception {
        changeMember(tenant, patch(path(tenant, target, "/restore")), null);
    }

    private void changeStatus(Tenant tenant, User target, String memberStatus) throws Exception {
        changeMember(tenant, patch(path(tenant, target, "/status")), "{\"status\":\"" + memberStatus + "\"}");
    }

    /** The member of the tenant with the organization as their default; a person who onboarded has a name. */
    private User member(Tenant tenant, boolean hasOnboarded) {
        User user = tenant.member().getUser();
        if (hasOnboarded) {
            user.setProfile(UserProfile.builder().firstName("Mert").lastName("Aksoy").build());
        }
        user.setDefaultOrganization(tenant.organization());
        return userRepository.saveAndFlush(user);
    }

    private String storedStatus(User user) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM shrine.users WHERE id = ?", String.class,
                user.getId());
    }

    private UUID storedDefault(User user) {
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT default_organization_id FROM shrine.users WHERE id = ?", user.getId());
        return (UUID) row.get("default_organization_id");
    }

    @Test
    @DisplayName("A person whose only membership is removed and restored is active again, with their organization")
    void restore_onlyMembership_isActiveWithTheOrganization() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User user = member(tenant, true);
        remove(tenant, user);
        assertEquals("PENDING_ONBOARDING", storedStatus(user));
        assertNull(storedDefault(user));

        // Act
        restore(tenant, user);

        // Assert
        assertEquals("ACTIVE", storedStatus(user));
        assertEquals(tenant.organization().getId(), storedDefault(user));
    }

    @Test
    @DisplayName("A person who never finished onboarding still has to do it after a restore")
    void restore_neverOnboarded_staysPending() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User user = member(tenant, false);
        remove(tenant, user);

        // Act
        restore(tenant, user);

        // Assert
        assertEquals("PENDING_ONBOARDING", storedStatus(user));
        assertNull(storedDefault(user));
    }

    @Test
    @DisplayName("A person who moved on to another organization keeps it as their default after a restore")
    void restore_otherMembership_keepsTheOtherDefault() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User user = member(tenant, true);
        Organization other = createOrganization();
        createMember(other, user, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE);
        remove(tenant, user);

        // Act
        restore(tenant, user);

        // Assert
        assertEquals("ACTIVE", storedStatus(user));
        assertEquals(other.getId(), storedDefault(user));
    }

    @Test
    @DisplayName("A membership that was disabled when it was removed gives no default until it is enabled")
    void restore_disabledMembership_givesTheDefaultOnlyWhenEnabled() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User user = member(tenant, true);
        changeStatus(tenant, user, "DISABLED");
        assertNull(storedDefault(user));
        remove(tenant, user);

        // Act
        restore(tenant, user);
        UUID defaultWhileDisabled = storedDefault(user);
        changeStatus(tenant, user, "ACTIVE");

        // Assert
        assertNull(defaultWhileDisabled);
        assertEquals("ACTIVE", storedStatus(user));
        assertEquals(tenant.organization().getId(), storedDefault(user));
    }

    @Test
    @DisplayName("An account its owner disabled is not opened by a removal and a restore")
    void restore_disabledAccount_staysDisabled() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        User user = member(tenant, true);
        jdbcTemplate.update("UPDATE shrine.users SET status = 'DISABLED' WHERE id = ?", user.getId());
        remove(tenant, user);

        // Act
        restore(tenant, user);

        // Assert
        assertEquals("DISABLED", storedStatus(user));
    }
}
