package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Purpose:
 * Reads the device baseline through the API against the Flyway-migrated schema: who may read it, and that
 * reading writes no row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class DeviceBaselineIT extends ObaIntegrationTest {

    private static final String BASELINES = "SELECT count(*) FROM shrine.device_baselines WHERE organization_id = ?";

    private Organization organization;
    private User owner;
    private User admin;
    private User member;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        grantEveryAppToEveryone(organization);
        String domain = uniqueDomain();
        owner = createActiveMember(organization, domain, OrganizationMemberRole.OWNER).getUser();
        admin = createActiveMember(organization, domain, OrganizationMemberRole.ADMIN).getUser();
        member = createActiveMember(organization, domain, OrganizationMemberRole.MEMBER).getUser();
    }

    private ResultActions getBaseline(User user) throws Exception {
        return mockMvc.perform(get("/device-baseline")
                .with(jwtOf(user))
                .header(CommonConstant.HEADER_ORGANIZATION_ID, organization.getId()));
    }

    @Nested
    @DisplayName("GET /device-baseline")
    class GetBaseline {

        @Test
        @DisplayName("An ADMIN reads the defaults of an organization without a baseline, and no row is written")
        void admin_readsTheDefaults() throws Exception {
            // Act and Assert: the defaults, with no editor and no change time.
            getBaseline(admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.screenLockSeconds").value(300))
                    .andExpect(jsonPath("$.data.updateDeadlineDays").value(14))
                    .andExpect(jsonPath("$.data.updatedAt").doesNotExist())
                    .andExpect(jsonPath("$.data.updatedById").doesNotExist())
                    .andExpect(jsonPath("$.data.updatedByFirstName").doesNotExist());
            // Assert: reading stored no baseline for the organization.
            assertEquals(0L, count(BASELINES, organization.getId()));
        }

        @Test
        @DisplayName("An OWNER reads the baseline too")
        void owner_readsTheBaseline() throws Exception {
            // Act and Assert: the OWNER reads the baseline.
            getBaseline(owner).andExpect(status().isOk());
        }

        @Test
        @DisplayName("A MEMBER is refused with 403")
        void member_isRefused() throws Exception {
            // Act and Assert: the MEMBER is refused.
            getBaseline(member).andExpect(status().isForbidden());
        }
    }
}
