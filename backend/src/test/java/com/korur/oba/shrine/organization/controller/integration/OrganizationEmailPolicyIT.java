package com.korur.oba.shrine.organization.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.AbstractTenantIT;

/**
 * The e-mail policy endpoints against the real schema: a stored policy is read back in alphabetical order,
 * only an ADMIN or OWNER reaches the handlers, and a refused change leaves the stored rows alone.
 */
class OrganizationEmailPolicyIT extends AbstractTenantIT {

    private ResultActions getPolicy(Tenant tenant, User actor) throws Exception {
        return mockMvc.perform(in(tenant, get("/organizations/" + tenant.id() + "/email-policy"), jwtOf(actor), null));
    }

    private ResultActions putPolicy(Tenant tenant, User actor, String body) throws Exception {
        return mockMvc.perform(in(tenant, put("/organizations/" + tenant.id() + "/email-policy"), jwtOf(actor), body));
    }

    private List<String> storedDomains(Tenant tenant) {
        return jdbcTemplate.queryForList("SELECT domain FROM shrine.organization_email_domains "
                + "WHERE organization_id = ?::uuid ORDER BY domain", String.class, tenant.id());
    }

    private String storedDomainRowId(Tenant tenant, String domain) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM shrine.organization_email_domains "
                + "WHERE organization_id = ?::uuid AND domain = ?", String.class, tenant.id(), domain);
    }

    private String storedGuestPolicy(Tenant tenant) {
        return jdbcTemplate.queryForObject("SELECT guest_email_policy::text FROM shrine.organizations WHERE id = ?::uuid",
                String.class, tenant.id());
    }

    @Test
    void adminPutsPolicyThenGets_returnsSamePolicyInAlphabeticalOrder() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();

        putPolicy(tenant, admin, "{\"allowedDomains\":[\"korur.com\",\"fepatex.nl\"],\"guestPolicy\":\"ALLOWED_DOMAINS\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowedDomains[0]").value("fepatex.nl"))
                .andExpect(jsonPath("$.data.allowedDomains[1]").value("korur.com"))
                .andExpect(jsonPath("$.data.guestPolicy").value("ALLOWED_DOMAINS"));

        getPolicy(tenant, admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowedDomains.length()").value(2))
                .andExpect(jsonPath("$.data.allowedDomains[0]").value("fepatex.nl"))
                .andExpect(jsonPath("$.data.guestPolicy").value("ALLOWED_DOMAINS"));
        assertEquals(List.of("fepatex.nl", "korur.com"), storedDomains(tenant));
        assertEquals("ALLOWED_DOMAINS", storedGuestPolicy(tenant));
    }

    @Test
    void ownerReplacesPolicy_storesOnlyTheNewList() throws Exception {
        Tenant tenant = newTenant();
        User owner = tenant.owner().getUser();
        putPolicy(tenant, owner, "{\"allowedDomains\":[\"korur.com\",\"old.com\"],\"guestPolicy\":\"ANY_DOMAIN\"}")
                .andExpect(status().isOk());

        putPolicy(tenant, owner, "{\"allowedDomains\":[\"korur.com\",\"fepatex.nl\"],\"guestPolicy\":\"NO_GUESTS\"}")
                .andExpect(status().isOk());

        assertEquals(List.of("fepatex.nl", "korur.com"), storedDomains(tenant));
        assertEquals("NO_GUESTS", storedGuestPolicy(tenant));
    }

    @Test
    void replacementKeepingADomain_keepsItsRowAndAnswersTheNewList() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        putPolicy(tenant, admin, "{\"allowedDomains\":[\"korur.com\",\"old.com\"],\"guestPolicy\":\"ANY_DOMAIN\"}")
                .andExpect(status().isOk());
        String keptRowId = storedDomainRowId(tenant, "korur.com");

        putPolicy(tenant, admin, "{\"allowedDomains\":[\"fepatex.nl\",\"korur.com\"],\"guestPolicy\":\"ANY_DOMAIN\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowedDomains.length()").value(2))
                .andExpect(jsonPath("$.data.allowedDomains[0]").value("fepatex.nl"))
                .andExpect(jsonPath("$.data.allowedDomains[1]").value("korur.com"));

        assertEquals(keptRowId, storedDomainRowId(tenant, "korur.com"));
        assertEquals(List.of("fepatex.nl", "korur.com"), storedDomains(tenant));
    }

    @Test
    void getWithoutPolicy_returnsEmptyListAndAnyDomain() throws Exception {
        Tenant tenant = newTenant();

        getPolicy(tenant, tenant.admin().getUser())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowedDomains.length()").value(0))
                .andExpect(jsonPath("$.data.guestPolicy").value("ANY_DOMAIN"));
    }

    @Test
    void memberPuts_answers403AndChangesNothing() throws Exception {
        Tenant tenant = newTenant();

        putPolicy(tenant, tenant.member().getUser(),
                "{\"allowedDomains\":[\"korur.com\"],\"guestPolicy\":\"ALLOWED_DOMAINS\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));

        assertEquals(List.of(), storedDomains(tenant));
        assertEquals("ANY_DOMAIN", storedGuestPolicy(tenant));
    }

    @Test
    void memberGets_answers403() throws Exception {
        Tenant tenant = newTenant();

        getPolicy(tenant, tenant.member().getUser())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    @Test
    void duplicateDomain_answers422OrgVal007AndChangesNothing() throws Exception {
        Tenant tenant = newTenant();

        putPolicy(tenant, tenant.admin().getUser(),
                "{\"allowedDomains\":[\"korur.com\",\"korur.com\"],\"guestPolicy\":\"ALLOWED_DOMAINS\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("ORG_VAL_007"));

        assertEquals(List.of(), storedDomains(tenant));
    }

    @Test
    void restrictedPolicyWithoutDomains_answers422OrgVal008() throws Exception {
        Tenant tenant = newTenant();

        putPolicy(tenant, tenant.admin().getUser(), "{\"allowedDomains\":[],\"guestPolicy\":\"NO_GUESTS\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("ORG_VAL_008"));

        assertEquals("ANY_DOMAIN", storedGuestPolicy(tenant));
    }

    @Test
    void upperCaseDomain_answers422GenVal001() throws Exception {
        Tenant tenant = newTenant();

        putPolicy(tenant, tenant.admin().getUser(),
                "{\"allowedDomains\":[\"Korur.com\"],\"guestPolicy\":\"ALLOWED_DOMAINS\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    void unknownGuestPolicy_answers400() throws Exception {
        Tenant tenant = newTenant();

        putPolicy(tenant, tenant.admin().getUser(), "{\"allowedDomains\":[],\"guestPolicy\":\"EVERYONE\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
    }

    @Test
    void headerOfAnotherOrganization_answers400OrgApi002() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();

        mockMvc.perform(in(other, get("/organizations/" + tenant.id() + "/email-policy"),
                jwtOf(other.admin().getUser()), null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("ORG_API_002"));
    }

    @Test
    void savingThePolicy_writesOneAuditEntry() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();

        putPolicy(tenant, admin, "{\"allowedDomains\":[\"korur.com\"],\"guestPolicy\":\"ALLOWED_DOMAINS\"}")
                .andExpect(status().isOk());

        assertEquals(1L, count("SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ?::uuid "
                + "AND action = 'EMAIL_POLICY_UPDATED' AND user_id = ?::uuid "
                + "AND new_values ->> 'guestPolicy' = 'ALLOWED_DOMAINS'", tenant.id(), admin.getId().toString()));
    }
}
