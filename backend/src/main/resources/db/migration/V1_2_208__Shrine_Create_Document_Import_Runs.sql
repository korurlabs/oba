-- Oba Database Schema - Shrine: Create Document Import Runs
-- V1_2_208__Shrine_Create_Document_Import_Runs.sql
--
-- The SharePoint import is recorded in document_import_runs, one row per run
-- with the report it produced.
--
-- Delete rules:
--   document_import_runs_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its import runs.
--
-- Indexes:
--   document_import_runs_organization_id_running_uk allows one RUNNING run per
--     organization, so a second start is refused by the database even in a race.
--   document_import_runs_organization_id_created_at_idx serves the run lookup of
--     an organization, newest first, and the organization foreign key.
--
-- Widened: document_folders.name to 255, the SharePoint name limit, so imported
-- folders keep their names. Widening a VARCHAR needs no table rewrite.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_document_import_mode_enum AS ENUM ('DRY_RUN', 'COPY');
CREATE TYPE shrine_document_import_status_enum AS ENUM ('RUNNING', 'SUCCEEDED', 'FAILED', 'INTERRUPTED');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.document_import_runs (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    started_by_id UUID NOT NULL,
    mode shrine_document_import_mode_enum NOT NULL,
    status shrine_document_import_status_enum NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE,
    report JSONB,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT document_import_runs_pk PRIMARY KEY (id),
    CONSTRAINT document_import_runs_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE
);

-- =====================================================
-- 3. Alter tables
-- =====================================================

ALTER TABLE shrine.document_folders ALTER COLUMN name TYPE VARCHAR(255);

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE UNIQUE INDEX document_import_runs_organization_id_running_uk ON shrine.document_import_runs USING btree (organization_id) WHERE status = 'RUNNING';
CREATE INDEX document_import_runs_organization_id_created_at_idx ON shrine.document_import_runs USING btree (organization_id, created_at DESC);
