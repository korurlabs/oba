package com.korur.oba.apps.otak.outreach.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.support.AbstractOtakDocumentsIT;
import com.korur.oba.connect.notification.client.MsGraphClient;
import com.korur.oba.connect.notification.dto.Mail;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves, through the real security chain and the migrated schema, that an admin sends a test of a
 * draft to an internal address and reads it back, that a member may not send one, that an outsider,
 * a SENT outreach and a Graph failure store nothing, that every member reads the
 * test sends of an outreach newest first, that a guest reads none, that the test sends of an
 * outreach of another organization answer not found, that deleting a DRAFT or a SENT outreach
 * deletes its test sends, and that test sends never show up as outreaches. Also proves that an admin
 * converts a sent rehearsal into a test send of another outreach, deleting the rehearsal and its
 * mail, and that a member, another organization, an outsider recipient, an unsent rehearsal and
 * the outreach itself as target change nothing.
 */
class OutreachTestSendIT extends AbstractOtakDocumentsIT {

    private static final String OUTREACH_NOT_FOUND_CODE = "OTK_NOT_005";

    @MockitoBean
    private MsGraphClient msGraphClient;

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

    private String createMailSender() {
        return jdbcTemplate.queryForObject("INSERT INTO otak.mail_senders (mail_address, added_by, organization_id, type) "
                + "VALUES (?, ?::uuid, ?::uuid, 'PERSONAL') RETURNING id::text", String.class,
                "sales" + uniqueSuffix() + "@" + tenant.domain(), admin.userId(), tenant.id());
    }

    private static String testSendBody(String mailSenderId, String recipient) {
        return "{\"mailSenderId\":\"" + mailSenderId + "\",\"recipient\":\"" + recipient + "\"}";
    }

    private String outreachStatus(String outreach) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM otak.outreaches WHERE id = ?::uuid", String.class,
                outreach);
    }

    private long testSendsOf(String outreach) {
        return count("SELECT count(*) FROM otak.outreach_test_sends WHERE outreach_id = ?::uuid", outreach);
    }

    private String conversionPath(String outreach) {
        return OUTREACHES_PATH + "/" + outreach + "/test-send-conversion";
    }

    private static String conversionBody(String targetOutreachId) {
        return "{\"targetOutreachId\":\"" + targetOutreachId + "\"}";
    }

    /** Creates another MAIL outreach of the tenant, the real outreach a rehearsal is converted into. */
    private String createTargetOutreach() throws Exception {
        String relationId = createRelation(tenant, admin, "Target relation " + uniqueSuffix());
        String contactId = createContact(tenant, admin, relationId, "piet" + uniqueSuffix() + "@fabrikam.example");
        String target = read(createOutreachResult(tenant, admin, relationId, contactId, "Real " + uniqueSuffix()),
                "$.data.id");
        markSent(target);
        return target;
    }

    /** Marks the outreach as sent from the mail sender to an address, as a rehearsal send leaves it. */
    private void markSentTo(String outreach, String address, String mailSenderId) {
        jdbcTemplate.update("UPDATE otak.outreaches SET status = CAST('SENT' AS otak_outreach_status_enum), "
                + "sent_at = now(), sent_to = ?, mail_sender_id = ?::uuid WHERE id = ?::uuid", address, mailSenderId,
                outreach);
    }

    private String mailIdOf(String outreach) {
        return jdbcTemplate.queryForObject("SELECT mail_id::text FROM otak.outreaches WHERE id = ?::uuid",
                String.class, outreach);
    }

    private long outreachesWithId(String outreach) {
        return count("SELECT count(*) FROM otak.outreaches WHERE id = ?::uuid", outreach);
    }

    @Test
    void admin_convertSentRehearsal_answers201AndMovesItsSnapshotToTheTarget() throws Exception {
        String senderId = createMailSender();
        String target = createTargetOutreach();
        markSentTo(outreachId, admin.email(), senderId);
        String mailId = mailIdOf(outreachId);

        MvcResult converted = mockMvc.perform(in(tenant, post(conversionPath(outreachId)), admin.jwt(),
                        conversionBody(target)))
                .andExpect(status().isCreated()).andReturn();

        assertThat(read(converted, "$.data.outreachId")).isEqualTo(target);
        assertThat(read(converted, "$.data.sentTo")).isEqualTo(admin.email());
        assertThat(read(converted, "$.data.mailSenderId")).isEqualTo(senderId);
        assertThat(read(converted, "$.data.subject")).isEqualTo("Subject");
        assertThat(read(converted, "$.data.body")).isEqualTo("Body");
        assertThat(outreachesWithId(outreachId)).isZero();
        assertThat(count("SELECT count(*) FROM otak.mails WHERE id = ?::uuid", mailId)).isZero();
        assertThat(testSendsOf(target)).isEqualTo(1);
        verifyNoInteractions(msGraphClient);
    }

    @Test
    void member_convert_answers403AndKeepsTheOutreach() throws Exception {
        String senderId = createMailSender();
        String target = createTargetOutreach();
        markSentTo(outreachId, admin.email(), senderId);

        mockMvc.perform(in(tenant, post(conversionPath(outreachId)), member.jwt(), conversionBody(target)))
                .andExpect(status().isForbidden());

        assertThat(outreachesWithId(outreachId)).isEqualTo(1);
        assertThat(testSendsOf(target)).isZero();
    }

    @Test
    void convertWithHeaderOfAnotherOrganization_answers404AndKeepsTheOutreach() throws Exception {
        String senderId = createMailSender();
        String target = createTargetOutreach();
        markSentTo(outreachId, admin.email(), senderId);
        Tenant other = newTenant();
        Person otherAdmin = signInAs(other, OrganizationMemberRole.ADMIN, "otakother");

        MvcResult result = mockMvc.perform(in(other, post(conversionPath(outreachId)), otherAdmin.jwt(),
                        conversionBody(target)))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains(OUTREACH_NOT_FOUND_CODE);
        assertThat(outreachesWithId(outreachId)).isEqualTo(1);
        assertThat(testSendsOf(target)).isZero();
    }

    @Test
    void admin_convertOfARehearsalSentToAnOutsider_answers422OtkVal020AndKeepsTheOutreach() throws Exception {
        String target = createTargetOutreach();
        markSent(outreachId);

        MvcResult result = mockMvc.perform(in(tenant, post(conversionPath(outreachId)), admin.jwt(),
                        conversionBody(target)))
                .andExpect(status().isUnprocessableEntity()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("OTK_VAL_020");
        assertThat(outreachesWithId(outreachId)).isEqualTo(1);
        assertThat(testSendsOf(target)).isZero();
    }

    @Test
    void admin_convertOfADraft_answers409AndKeepsTheOutreach() throws Exception {
        String target = createTargetOutreach();

        MvcResult result = mockMvc.perform(in(tenant, post(conversionPath(outreachId)), admin.jwt(),
                        conversionBody(target)))
                .andExpect(status().isConflict()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("OTK_STA_011");
        assertThat(outreachStatus(outreachId)).isEqualTo("DRAFT");
        assertThat(testSendsOf(target)).isZero();
    }

    @Test
    void admin_convertIntoItself_answers422GenVal001AndKeepsTheOutreach() throws Exception {
        String senderId = createMailSender();
        markSentTo(outreachId, admin.email(), senderId);

        MvcResult result = mockMvc.perform(in(tenant, post(conversionPath(outreachId)), admin.jwt(),
                        conversionBody(outreachId)))
                .andExpect(status().isUnprocessableEntity()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("GEN_VAL_001");
        assertThat(outreachesWithId(outreachId)).isEqualTo(1);
        assertThat(testSendsOf(outreachId)).isZero();
    }

    @Test
    void admin_sendToOwnAddress_answers201AndTheListShowsTheSnapshot() throws Exception {
        String senderId = createMailSender();

        MvcResult sent = mockMvc.perform(in(tenant, post(testSendsPath(outreachId)), admin.jwt(),
                        testSendBody(senderId, admin.email())))
                .andExpect(status().isCreated()).andReturn();

        ArgumentCaptor<Mail> mail = ArgumentCaptor.forClass(Mail.class);
        verify(msGraphClient).sendEmail(mail.capture());
        assertThat(mail.getValue().recipients()).containsExactly(admin.email());
        assertThat(read(sent, "$.data.sentTo")).isEqualTo(admin.email());
        assertThat(read(sent, "$.data.subject")).isEqualTo("Subject");
        assertThat(read(sent, "$.data.body")).isEqualTo("Body");
        assertThat(outreachStatus(outreachId)).isEqualTo("DRAFT");
        MvcResult listed = mockMvc.perform(in(tenant, get(testSendsPath(outreachId)), member.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(read(listed, "$.data[0].id")).isEqualTo(read(sent, "$.data.id"));
    }

    @Test
    void member_send_answers403AndSendsNothing() throws Exception {
        String senderId = createMailSender();

        mockMvc.perform(in(tenant, post(testSendsPath(outreachId)), member.jwt(),
                        testSendBody(senderId, member.email())))
                .andExpect(status().isForbidden());

        verifyNoInteractions(msGraphClient);
        assertThat(testSendsOf(outreachId)).isZero();
    }

    @Test
    void admin_sendToAnOutsider_answers422OtkVal020AndStoresNothing() throws Exception {
        String senderId = createMailSender();

        MvcResult result = mockMvc.perform(in(tenant, post(testSendsPath(outreachId)), admin.jwt(),
                        testSendBody(senderId, "jan@fabrikam.example")))
                .andExpect(status().isUnprocessableEntity()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("OTK_VAL_020");
        verifyNoInteractions(msGraphClient);
        assertThat(testSendsOf(outreachId)).isZero();
    }

    @Test
    void admin_sendOfASentOutreach_answers409() throws Exception {
        String senderId = createMailSender();
        markSent(outreachId);

        MvcResult result = mockMvc.perform(in(tenant, post(testSendsPath(outreachId)), admin.jwt(),
                        testSendBody(senderId, admin.email())))
                .andExpect(status().isConflict()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("OTK_STA_011");
        verifyNoInteractions(msGraphClient);
    }

    @Test
    void admin_sendThatGraphFails_answers502AndStoresNothing() throws Exception {
        String senderId = createMailSender();
        doThrow(new IllegalStateException("graph down")).when(msGraphClient).sendEmail(any(Mail.class));

        MvcResult result = mockMvc.perform(in(tenant, post(testSendsPath(outreachId)), admin.jwt(),
                        testSendBody(senderId, admin.email())))
                .andExpect(status().isBadGateway()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("NTF_UPS_001");
        assertThat(testSendsOf(outreachId)).isZero();
        assertThat(outreachStatus(outreachId)).isEqualTo("DRAFT");
    }

    @Test
    void sendWithHeaderOfAnotherOrganization_answers404AndSendsNothing() throws Exception {
        String senderId = createMailSender();
        Tenant other = newTenant();
        Person otherAdmin = signInAs(other, OrganizationMemberRole.ADMIN, "otakother");

        MvcResult result = mockMvc.perform(in(other, post(testSendsPath(outreachId)), otherAdmin.jwt(),
                        testSendBody(senderId, otherAdmin.email())))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains(OUTREACH_NOT_FOUND_CODE);
        verifyNoInteractions(msGraphClient);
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
    void admin_deleteOfASentOutreach_removesItsTestSends() throws Exception {
        insertTestSend(outreachId, "Versie 1", "2026-12-18T09:00:00Z");
        markSent(outreachId);

        mockMvc.perform(in(tenant, delete(OUTREACHES_PATH + "/" + outreachId), admin.jwt(), null))
                .andExpect(status().isOk());

        assertThat(testSendsOf(outreachId)).isZero();
        assertThat(count("SELECT count(*) FROM otak.outreaches WHERE id = ?::uuid", outreachId)).isZero();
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
