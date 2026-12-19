-- Oba Database Schema - Otak: Create Outreach Test Sends
-- V1_2_215__Otak_Create_Outreach_Test_Sends.sql
--
-- A test send is the record of one rehearsal of a mail outreach: the mail as
-- it stood (subject, plain-text body, names of the attached files) went to an
-- internal address from a chosen mail sender, and the outreach itself stayed
-- as it was. The row is a snapshot and never changes after it is written.
--
-- Table: otak.outreach_test_sends. It has no organization_id: every read and
-- write goes through an outreach that was already checked against the
-- organization, so the outreach foreign key is enough to scope a row.
--
--   outreach_test_sends_outreach_id_fk ON DELETE CASCADE: the tests belong to
--     the outreach, so deleting a DRAFT outreach deletes its test sends.
--   outreach_test_sends_mail_sender_id_fk ON DELETE SET NULL: the test outlives
--     a removed mail sender; mail_sender_address keeps the address it was sent
--     from, which is why mail_sender_id is nullable.
--
-- mail_sender_address is nullable only for a test send made from an old
-- rehearsal outreach whose sender is gone. sent_to is the internal recipient.
-- subject is VARCHAR(255) as otak.mail_templates.subject, body is TEXT, and
-- attachment_names is a JSONB array of file names in upload order (inline
-- signature pictures excluded), never null and empty by default. The bytes of
-- the attachments are not copied.
--
-- Indexes:
--   outreach_test_sends_outreach_id_sent_at_idx serves the list of an outreach,
--     newest first, and the outreach foreign key and its cascade.
--   outreach_test_sends_mail_sender_id_idx serves the mail sender foreign key
--     and its SET NULL when a sender is deleted.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE otak.outreach_test_sends (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    outreach_id UUID NOT NULL,
    mail_sender_id UUID,
    mail_sender_address VARCHAR(254),
    sent_to VARCHAR(254) NOT NULL,
    sent_at TIMESTAMP WITH TIME ZONE NOT NULL,
    subject VARCHAR(255) NOT NULL,
    body TEXT NOT NULL,
    attachment_names JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT outreach_test_sends_pk PRIMARY KEY (id),
    CONSTRAINT outreach_test_sends_outreach_id_fk FOREIGN KEY (outreach_id) REFERENCES otak.outreaches(id) ON DELETE CASCADE,
    CONSTRAINT outreach_test_sends_mail_sender_id_fk FOREIGN KEY (mail_sender_id) REFERENCES otak.mail_senders(id) ON DELETE SET NULL
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX outreach_test_sends_outreach_id_sent_at_idx ON otak.outreach_test_sends USING btree (outreach_id, sent_at DESC);
CREATE INDEX outreach_test_sends_mail_sender_id_idx ON otak.outreach_test_sends USING btree (mail_sender_id);
