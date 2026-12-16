-- Oba Database Schema - Shrine: Add File Documents
-- V1_2_207__Shrine_Add_File_Documents.sql
--
-- A document is either HTML (as today: a designed HTML file and its PDF, with an
-- owner, a legal entity, a type and a language) or FILE (one stored file of any
-- type, with none of those). FILE documents are what the SharePoint import
-- creates.
--
-- Delete rules:
--   The existing documents foreign keys are unchanged. The legal entity key is a
--     composite with MATCH SIMPLE, so a FILE document with a null legal_entity_id
--     is not checked against any legal entity.
--
-- Existing rows: every document row before this migration is HTML, so kind is
-- added with the default 'HTML' and the default is dropped afterwards; new rows
-- must state their kind. The check documents_kind_fields_check is validated
-- against those rows when it is added; they all have the five owner fields set.
--
-- Constraints:
--   documents_kind_fields_check keeps the two kinds apart: an HTML row has the
--     five owner fields and no file columns, a FILE row has the file columns and
--     none of the owner fields or HTML and PDF blobs. Half-filled rows are refused.
--
-- Indexes:
--   documents_organization_id_source_item_id_uk makes the SharePoint item id
--     unique per organization, so a rerun can not copy a file twice; it also
--     serves the skip lookup by item id. It is partial, so HTML documents and
--     files without a source are not indexed.
--
-- Widened: documents.title and document_folders.name to 255, the SharePoint name
-- limit. Widening a VARCHAR is a catalog change without a table rewrite.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_document_kind_enum AS ENUM ('HTML', 'FILE');

-- =====================================================
-- 2. Alter tables
-- =====================================================

ALTER TABLE shrine.documents ADD COLUMN kind shrine_document_kind_enum NOT NULL DEFAULT 'HTML';
ALTER TABLE shrine.documents ALTER COLUMN kind DROP DEFAULT;

ALTER TABLE shrine.documents ALTER COLUMN legal_entity_id DROP NOT NULL;
ALTER TABLE shrine.documents ALTER COLUMN entity_type DROP NOT NULL;
ALTER TABLE shrine.documents ALTER COLUMN entity_id DROP NOT NULL;
ALTER TABLE shrine.documents ALTER COLUMN type DROP NOT NULL;
ALTER TABLE shrine.documents ALTER COLUMN language DROP NOT NULL;

ALTER TABLE shrine.documents ADD COLUMN file_blob_url VARCHAR(500);
ALTER TABLE shrine.documents ADD COLUMN file_name VARCHAR(255);
ALTER TABLE shrine.documents ADD COLUMN content_type VARCHAR(100);
ALTER TABLE shrine.documents ADD COLUMN file_size BIGINT;
ALTER TABLE shrine.documents ADD COLUMN source_item_id VARCHAR(100);
ALTER TABLE shrine.documents ADD COLUMN source_modified_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE shrine.documents ADD COLUMN source_modified_by VARCHAR(255);

ALTER TABLE shrine.documents ALTER COLUMN title TYPE VARCHAR(255);
ALTER TABLE shrine.document_folders ALTER COLUMN name TYPE VARCHAR(255);

ALTER TABLE shrine.documents ADD CONSTRAINT documents_kind_fields_check CHECK (
    (kind = 'HTML'
        AND legal_entity_id IS NOT NULL AND entity_type IS NOT NULL AND entity_id IS NOT NULL
        AND type IS NOT NULL AND language IS NOT NULL
        AND file_blob_url IS NULL AND file_name IS NULL AND content_type IS NULL AND file_size IS NULL
        AND source_item_id IS NULL AND source_modified_at IS NULL AND source_modified_by IS NULL)
    OR
    (kind = 'FILE'
        AND legal_entity_id IS NULL AND entity_type IS NULL AND entity_id IS NULL
        AND type IS NULL AND language IS NULL
        AND html_blob_url IS NULL AND pdf_blob_url IS NULL
        AND file_blob_url IS NOT NULL AND file_name IS NOT NULL AND content_type IS NOT NULL
        AND file_size IS NOT NULL AND file_size >= 0)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX documents_organization_id_source_item_id_uk ON shrine.documents USING btree (organization_id, source_item_id) WHERE source_item_id IS NOT NULL;
