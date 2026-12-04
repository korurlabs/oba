-- Oba Database Schema - Otak: Document Type Signature And Mail Signature Link
-- V1_2_154__Otak_Document_Type_Signature.sql
--
-- A mail signature is a document template of the new type SIGNATURE: an HTML
-- file of the organization that holds one signature table, in one language. The
-- PDF of such a template is optional. No new table is needed.
--
-- The mail of an outreach may name the signature template it is sent with, in
-- otak.mails.signature_template_id. The send reads the template's HTML at that
-- moment and places it between the body and the footer.
--
-- The document type enum gains SIGNATURE. It is not used in this file, so the
-- value may be added in the same transaction as the column.
--
-- Delete rules:
--   mails_signature_template_id_fk ON DELETE SET NULL: deleting a signature
--     template leaves its mails without a signature, as the mail template link
--     of a mail does; a mail is never blocked by or deleted with its signature.
--
-- Indexes:
--   mails_signature_template_id_idx serves the signature foreign key and its
--     SET NULL on a template delete.

-- =====================================================
-- 1. Add SIGNATURE to the document type enum
-- =====================================================

ALTER TYPE shrine_document_type_enum ADD VALUE IF NOT EXISTS 'SIGNATURE';

-- =====================================================
-- 2. Link a mail to its signature template
-- =====================================================

ALTER TABLE otak.mails ADD COLUMN signature_template_id UUID;

ALTER TABLE otak.mails
    ADD CONSTRAINT mails_signature_template_id_fk
    FOREIGN KEY (signature_template_id) REFERENCES shrine.document_templates(id) ON DELETE SET NULL;

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX mails_signature_template_id_idx ON otak.mails USING btree (signature_template_id);
