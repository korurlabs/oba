package com.korur.oba.shrine.organization.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberRoleUpdateRequest;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberService;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Several owners per organization against the real schema. Only an OWNER grants OWNER or changes or
 * removes another OWNER, the last active OWNER is never demoted or removed, and nobody changes their own
 * role.
 */
class OrganizationMemberRoleIT extends AbstractTenantIT {

    @Autowired
    private OrganizationMemberService organizationMemberService;

    private ResultActions changeRole(Tenant tenant, User actor, User target, OrganizationMemberRole role)
            throws Exception {
        return mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/members/" + target.getId() + "/role"),
                jwtOf(actor), "{\"role\":\"" + role.name() + "\"}"));
    }

    private String storedRole(Tenant tenant, User user) {
        return jdbcTemplate.queryForObject("SELECT role::text FROM shrine.organization_members "
                + "WHERE organization_id = ?::uuid AND user_id = ?::uuid AND deleted = FALSE", String.class,
                tenant.id(), user.getId().toString());
    }

    private long activeOwners(Tenant tenant) {
        return count("SELECT count(*) FROM shrine.organization_members WHERE organization_id = ?::uuid "
                + "AND role = 'OWNER' AND status = 'ACTIVE' AND deleted = FALSE", tenant.id());
    }

    /** A second ACTIVE OWNER of the tenant's organization. */
    private User secondOwner(Tenant tenant) {
        return createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.OWNER).getUser();
    }

    @Test
    void ownerPromotesAdminToOwner_storesOwnerAndReturnsIt() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();

        changeRole(tenant, tenant.owner().getUser(), admin, OrganizationMemberRole.OWNER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("OWNER"));

        assertEquals("OWNER", storedRole(tenant, admin));
        assertEquals(2L, activeOwners(tenant));
    }

    @Test
    void adminGrantsOwner_answers403OnlyOwnerCanGrantOwnerAndChangesNothing() throws Exception {
        Tenant tenant = newTenant();
        User member = tenant.member().getUser();

        changeRole(tenant, tenant.admin().getUser(), member, OrganizationMemberRole.OWNER)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_007"))
                .andExpect(jsonPath("$.error.errorValues.requiredRole").value("OWNER"))
                .andExpect(jsonPath("$.error.errorValues.actualRole").value("ADMIN"));

        assertEquals("MEMBER", storedRole(tenant, member));
        assertEquals(1L, activeOwners(tenant));
    }

    @Test
    void adminDemotesOwner_answers403AdminCannotModifyOwnerAndChangesNothing() throws Exception {
        Tenant tenant = newTenant();
        User owner = tenant.owner().getUser();
        secondOwner(tenant);

        changeRole(tenant, tenant.admin().getUser(), owner, OrganizationMemberRole.MEMBER)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_006"));

        assertEquals("OWNER", storedRole(tenant, owner));
        assertEquals(2L, activeOwners(tenant));
    }

    @Test
    void ownerDemotesAnotherOwner_storesTheNewRole() throws Exception {
        Tenant tenant = newTenant();
        User other = secondOwner(tenant);

        changeRole(tenant, tenant.owner().getUser(), other, OrganizationMemberRole.ADMIN)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("ADMIN"));

        assertEquals("ADMIN", storedRole(tenant, other));
        assertEquals(1L, activeOwners(tenant));
    }

    @Test
    void ownerDemotesThemselves_answers403CannotUpdateOwnRoleEvenWithAnotherOwner() throws Exception {
        Tenant tenant = newTenant();
        User owner = tenant.owner().getUser();
        secondOwner(tenant);

        changeRole(tenant, owner, owner, OrganizationMemberRole.ADMIN)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_004"));

        assertEquals("OWNER", storedRole(tenant, owner));
    }

    @Test
    void demotingTheLastActiveOwner_isRefusedWithConflictLastOwner() {
        // The handler admits only an active member, so an owner acting on the last active owner is a second
        // owner whose membership is disabled; the service is called directly to reach the check.
        Tenant tenant = newTenant();
        User owner = tenant.owner().getUser();
        String suffix = uniqueSuffix();
        OrganizationMember disabledOwner = createMember(tenant.organization(),
                createUser("kc-" + suffix, "owner" + suffix + "@" + tenant.domain()),
                OrganizationMemberRole.OWNER, OrganizationMemberStatus.DISABLED);
        UUID organizationId = tenant.organization().getId();

        ConflictException exception = assertThrows(ConflictException.class,
                () -> organizationMemberService.changeMemberRole(disabledOwner.getUser(), organizationId, owner.getId(),
                        new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.ADMIN)));

        assertEquals("ORG_STA_008", exception.getErrorCode());
        assertEquals("OWNER", storedRole(tenant, owner));
        assertEquals(1L, activeOwners(tenant));
    }

    @Test
    void twoOwnersDemotingEachOtherAtOnce_leaveOneOwner() throws Exception {
        Tenant tenant = newTenant();
        User first = tenant.owner().getUser();
        User second = secondOwner(tenant);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Integer>> calls = List.of(
                    () -> {
                        start.await();
                        return changeRole(tenant, first, second, OrganizationMemberRole.ADMIN)
                                .andReturn().getResponse().getStatus();
                    },
                    () -> {
                        start.await();
                        return changeRole(tenant, second, first, OrganizationMemberRole.ADMIN)
                                .andReturn().getResponse().getStatus();
                    });
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> call : calls) {
                futures.add(executor.submit(call));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }

            assertEquals(1, statuses.stream().filter(code -> code == 200).count(), "statuses: " + statuses);
            assertTrue(statuses.stream().anyMatch(code -> code == 403 || code == 409), "statuses: " + statuses);
            assertEquals(1L, activeOwners(tenant));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void soleOwnerRemovesThemselves_answers409LastOwnerAndStaysAMember() throws Exception {
        Tenant tenant = newTenant();
        User owner = tenant.owner().getUser();

        mockMvc.perform(in(tenant, delete("/organizations/" + tenant.id() + "/members/" + owner.getId()),
                        jwtOf(owner), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ORG_STA_008"));

        assertEquals("OWNER", storedRole(tenant, owner));
        assertEquals(1L, activeOwners(tenant));
    }

    @Test
    void ownerRemovesAnotherOwner_succeeds() throws Exception {
        Tenant tenant = newTenant();
        User other = secondOwner(tenant);

        mockMvc.perform(in(tenant, delete("/organizations/" + tenant.id() + "/members/" + other.getId()),
                        jwtOf(tenant.owner().getUser()), null))
                .andExpect(status().isOk());

        assertEquals(1L, activeOwners(tenant));
    }
}
