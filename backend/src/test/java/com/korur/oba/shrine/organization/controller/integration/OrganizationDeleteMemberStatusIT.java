package com.korur.oba.shrine.organization.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * DELETE /organizations/{organizationId} takes the last membership away from people with different account
 * statuses, against the real schema.
 */
class OrganizationDeleteMemberStatusIT extends ObaIntegrationTest {

    private User member(Organization organization, UserStatus accountStatus) {
        User user = createUser();
        user.setStatus(accountStatus);
        user.setDefaultOrganization(organization);
        User saved = userRepository.saveAndFlush(user);
        createMember(organization, saved, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE);
        return saved;
    }

    private Map<String, Object> storedUser(User user) {
        return jdbcTemplate.queryForMap(
                "SELECT status::text AS status, default_organization_id FROM shrine.users WHERE id = ?", user.getId());
    }

    @Test
    @DisplayName("An active account goes back to onboarding, and a disabled one stays disabled")
    void deleteOrganization_lastMembership_changesOnlyActiveAccounts() throws Exception {
        // Arrange: two people whose only organization this is.
        Organization organization = createOrganization();
        User owner = createUser();
        createMember(organization, owner, OrganizationMemberRole.OWNER, OrganizationMemberStatus.ACTIVE);
        User active = member(organization, UserStatus.ACTIVE);
        User disabled = member(organization, UserStatus.DISABLED);

        // Act: the owner deletes it.
        mockMvc.perform(delete("/organizations/" + organization.getId()).with(jwtOf(owner)))
                .andExpect(status().isOk());

        // Assert: the statuses differ, and neither points to the deleted organization.
        assertEquals("PENDING_ONBOARDING", storedUser(active).get("status"));
        assertEquals("DISABLED", storedUser(disabled).get("status"));
        assertNull(storedUser(active).get("default_organization_id"));
        assertNull(storedUser(disabled).get("default_organization_id"));
    }
}
