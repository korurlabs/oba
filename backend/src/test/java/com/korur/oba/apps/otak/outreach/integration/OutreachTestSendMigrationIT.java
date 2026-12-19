package com.korur.oba.apps.otak.outreach.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Proves the migrated schema of outreach tests: an outreach no longer has a purpose column or
 * its enum type, and otak.outreach_test_sends exists with its keys and indexes, goes with its
 * outreach, outlives its mail sender with the address kept, and refuses a row without its
 * required snapshot.
 */
class OutreachTestSendMigrationIT extends AbstractTenantIT {

    private UUID organizationId;

    @BeforeEach
    void setUpTenant() {
        organizationId = newTenant().organization().getId();
    }

    private UUID outreach() {
        UUID relation = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO otak.relations (id, name, type, stage, organization_id) "
                + "VALUES (?, ?, 'CUSTOMER'::otak_relation_type_enum, 'DIRECT'::otak_pipeline_stage_enum, ?)",
                relation, "Rel " + uniqueSuffix(), organizationId);
        UUID mail = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO otak.mails (id, subject, body, language, organization_id, relation_id) "
                + "VALUES (?, 'Subject', 'Body', 'NL'::shrine_document_language_enum, ?, ?)",
                mail, organizationId, relation);
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO otak.outreaches (id, title, type, organization_id, relation_id, mail_id) "
                + "VALUES (?, 'Title', 'MAIL'::otak_outreach_type_enum, ?, ?, ?)", id, organizationId, relation, mail);
        return id;
    }

    private UUID mailSender() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO otak.mail_senders (id, mail_address, added_by, type, organization_id) "
                + "VALUES (?, ?, ?, 'PERSONAL'::otak_email_type_enum, ?)",
                id, "s" + uniqueSuffix() + "@example.com", UUID.randomUUID(), organizationId);
        return id;
    }

    private UUID testSend(UUID outreach, UUID sender) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO otak.outreach_test_sends (id, outreach_id, mail_sender_id, "
                + "mail_sender_address, sent_to, sent_at, subject, body) "
                + "VALUES (?, ?, ?, 'sales@korur.example', 'merthan@korur.example', CURRENT_TIMESTAMP, 'S', 'B')",
                id, outreach, sender);
        return id;
    }

    private long constraintCount(String name) {
        return count("SELECT count(*) FROM pg_constraint WHERE conname = ?", name);
    }

    private long indexCount(String name) {
        return count("SELECT count(*) FROM pg_indexes WHERE schemaname = 'otak' AND indexname = ?", name);
    }

    @Test
    void schema_afterMigrations_hasNoOutreachPurpose() {
        long columns = count("SELECT count(*) FROM information_schema.columns WHERE table_schema = 'otak' "
                + "AND table_name = 'outreaches' AND column_name = 'purpose'");
        long types = count("SELECT count(*) FROM pg_type WHERE typname = 'otak_outreach_purpose_enum'");

        assertEquals(0L, columns, "the purpose column is dropped");
        assertEquals(0L, types, "its enum type is dropped");
    }

    @Test
    void schema_afterMigrations_hasTheTestSendsTableWithItsKeysAndIndexes() {
        String table = jdbcTemplate.queryForObject("SELECT to_regclass('otak.outreach_test_sends')::text",
                String.class);

        assertEquals("otak.outreach_test_sends", table);
        assertEquals(1L, constraintCount("outreach_test_sends_pk"));
        assertEquals(1L, constraintCount("outreach_test_sends_outreach_id_fk"));
        assertEquals(1L, constraintCount("outreach_test_sends_mail_sender_id_fk"));
        assertEquals(1L, indexCount("outreach_test_sends_outreach_id_sent_at_idx"));
        assertEquals(1L, indexCount("outreach_test_sends_mail_sender_id_idx"));
    }

    @Test
    void insertTestSend_withoutAttachmentNames_defaultsToAnEmptyList() {
        UUID id = testSend(outreach(), null);

        assertEquals(1L, count("SELECT count(*) FROM otak.outreach_test_sends WHERE id = ? "
                + "AND attachment_names = '[]'::jsonb", id));
    }

    @Test
    void insertTestSend_withoutSentTo_isRejected() {
        UUID outreach = outreach();

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO otak.outreach_test_sends (outreach_id, sent_at, subject, body) "
                        + "VALUES (?, CURRENT_TIMESTAMP, 'S', 'B')", outreach));
    }

    @Test
    void insertTestSend_unknownOutreach_isRejected() {
        assertThrows(DataIntegrityViolationException.class, () -> testSend(UUID.randomUUID(), null));
    }

    @Test
    void deleteOutreach_removesItsTestSends() {
        UUID outreach = outreach();
        testSend(outreach, null);

        jdbcTemplate.update("DELETE FROM otak.outreaches WHERE id = ?", outreach);

        assertEquals(0L, count("SELECT count(*) FROM otak.outreach_test_sends WHERE outreach_id = ?", outreach));
    }

    @Test
    void deleteMailSender_keepsTheTestSendWithItsAddress() {
        UUID sender = mailSender();
        UUID id = testSend(outreach(), sender);

        jdbcTemplate.update("DELETE FROM otak.mail_senders WHERE id = ?", sender);

        assertEquals(1L, count("SELECT count(*) FROM otak.outreach_test_sends WHERE id = ? "
                + "AND mail_sender_id IS NULL AND mail_sender_address = 'sales@korur.example'", id));
    }
}
