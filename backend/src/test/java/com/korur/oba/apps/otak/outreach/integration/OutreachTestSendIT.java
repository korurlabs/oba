package com.korur.oba.apps.otak.outreach.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.support.AbstractOtakDocumentsIT;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves, through the real security chain and the migrated schema, that every member reads the
 * test sends of an outreach newest first, that a guest reads none, that the test sends of an
 * outreach of another organization answer not found, that deleting a DRAFT outreach deletes
 * its test sends, and that test sends never show up as outreaches.
 */
class OutreachTestSendIT extends AbstractOtakDocumentsIT {

    private static final String OUTREACH_NOT_FOUND_CODE = "OTK_NOT_005";

    private Tenant tenant;
    private Person member;
    private Person admin;
    private Person guest;
    private String outreachId;

    @BeforeEach
    void setUpTenantAndOutreach() throws Exception {
        tenant = newTenant();
        member = signIn(tenant, "otakmember");
        admin = signInAs(tenant, OrganizationMemberRole.ADMIN, "otakadmin");
        guest = signInAs(tenant, OrganizationMemberRole.GUEST, "otakguest");
        String relationId = createRelation(tenant, admin, "Relation " + uniqueSuffix());
        String contactId = createContact(tenant, admin, relationId, "jan" + uniqueSuffix() + "@fabrikam.example");
        outreachId = read(createOutreachResult(tenant, admin, relationId, contactId, "Outreach " + uniqueSuffix()),
                "$.data.id");
    }

    private String testSendsPath(String outreach) {
        return OUTREACHES_PATH + "/" + outreach + "/test-sends";
    }

    /** Stores a test send of the outreach as a test send leaves it behind. */
    private String insertTestSend(String outreach, String subject, String sentAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO otak.outreach_test_sends (id, outreach_id, mail_sender_address, sent_to, "
                        + "sent_at, subject, body, attachment_names) "
                        + "VALUES (?, ?::uuid, 'sales@korur.example', 'merthan@korur.example', ?::timestamptz, ?, "
                        + "'Body', '[\"Offerte.pdf\"]'::jsonb)",
                id, outreach, sentAt, subject);
        return id.toString();
    }

    private long testSendsOf(String outreach) {
        return count("SELECT count(*) FROM otak.outreach_test_sends WHERE outreach_id = ?::uuid", outreach);
    }

    @Test
    void member_list_answers200NewestFirstWithTheSnapshot() throws Exception {
        String oldest = insertTestSend(outreachId, "Versie 1", "2026-12-18T09:00:00Z");
        String newest = insertTestSend(outreachId, "Versie 2", "2026-12-19T10:15:00Z");

        MvcResult result = mockMvc.perform(in(tenant, get(testSendsPath(outreachId)), member.jwt(), null))
                .andExpect(status().isOk()).andReturn();

        assertThat(read(result, "$.data[0].id")).isEqualTo(newest);
        assertThat(read(result, "$.data[0].subject")).isEqualTo("Versie 2");
        assertThat(read(result, "$.data[0].outreachId")).isEqualTo(outreachId);
        assertThat(read(result, "$.data[0].sentTo")).isEqualTo("merthan@korur.example");
        assertThat(read(result, "$.data[0].mailSenderAddress")).isEqualTo("sales@korur.example");
        assertThat(read(result, "$.data[0].attachmentNames[0]")).isEqualTo("Offerte.pdf");
        assertThat(read(result, "$.data[1].id")).isEqualTo(oldest);
    }

    @Test
    void member_listOfAnOutreachWithoutTests_answers200WithAnEmptyList() throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(testSendsPath(outreachId)), member.jwt(), null))
                .andExpect(status().isOk()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("\"data\":[]");
    }

    @Test
    void guest_list_answers403() throws Exception {
        insertTestSend(outreachId, "Versie 1", "2026-12-18T09:00:00Z");

        MvcResult result = mockMvc.perform(in(tenant, get(testSendsPath(outreachId)), guest.jwt(), null))
                .andExpect(status().isForbidden()).andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("Versie 1");
    }

    @Test
    void listWithHeaderOfAnotherOrganization_answers404WithoutData() throws Exception {
        Tenant other = newTenant();
        Person otherAdmin = signInAs(other, OrganizationMemberRole.ADMIN, "otakother");
        insertTestSend(outreachId, "Versie 1", "2026-12-18T09:00:00Z");

        MvcResult result = mockMvc.perform(in(other, get(testSendsPath(outreachId)), otherAdmin.jwt(), null))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains(OUTREACH_NOT_FOUND_CODE)
                .doesNotContain("Versie 1");
    }

    @Test
    void list_unknownOutreach_answers404() throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(testSendsPath(UUID.randomUUID().toString())), member.jwt(),
                        null))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains(OUTREACH_NOT_FOUND_CODE);
    }

    @Test
    void admin_deleteOfADraft_removesItsTestSends() throws Exception {
        insertTestSend(outreachId, "Versie 1", "2026-12-18T09:00:00Z");
        insertTestSend(outreachId, "Versie 2", "2026-12-19T10:15:00Z");

        mockMvc.perform(in(tenant, delete(OUTREACHES_PATH + "/" + outreachId), admin.jwt(), null))
                .andExpect(status().isOk());

        assertThat(testSendsOf(outreachId)).isZero();
    }

    @Test
    void member_outreachList_doesNotCountTestSends() throws Exception {
        insertTestSend(outreachId, "Versie 1", "2026-12-18T09:00:00Z");

        MvcResult result = mockMvc.perform(in(tenant, get(OUTREACHES_PATH), member.jwt(), null))
                .andExpect(status().isOk()).andReturn();

        List<String> ids = JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].id");
        assertThat(ids).containsExactly(outreachId);
    }
}
