-- Oba Database Schema - Kazan: Soft Delete Backup Sources And Runs
-- V1_2_171__Kazan_Soft_Delete_Backup_Sources_And_Runs.sql
--
-- kazan.backup_sources and kazan.backup_runs become soft deleted (deleted BOOLEAN,
-- as SoftDeleteBaseEntity maps it), as tickets and pull request shares are.
-- Deleting a source marks the source and every run of it deleted; the rows stay,
-- so evidence that cited a run keeps a valid reference after that evidence was
-- deleted too. The application refuses the delete while live evidence uses a run
-- of the source, and reads leave deleted sources and runs out.
--
-- A deleted source no longer holds its display name or its resource: the two
-- unique keys only cover live rows, so the organization can follow the same server
-- again under the same name. The unique key of a run stays full: the runs of a
-- source are deleted with it, and a source followed again gets a new ID.
--
-- Delete rules:
--   backup_sources_connection_id_fk changes from ON DELETE RESTRICT to ON DELETE SET
--     NULL, and connection_id may now be null on a deleted source only
--     (backup_sources_connection_id_ck). Deleting an Azure connection clears it on
--     the deleted sources that used it, while a live source still refuses the delete
--     through the check; the connection delete answers that with 409 AZR_STA_002.
--   backup_sources_organization_id_fk and backup_runs_organization_id_fk ON DELETE
--     CASCADE are unchanged: deleting an organization deletes its sources and runs,
--     deleted ones included.
--   backup_runs_source_id_fk ON DELETE CASCADE is unchanged; sources are only soft
--     deleted, so it fires with an organization delete only.
--   compliance_evidence_backup_run_id_organization_id_fk ON DELETE NO ACTION is
--     unchanged; a run is never hard deleted outside an organization delete.
--
-- Indexes:
--   backup_sources_organization_id_name_uk          now a partial unique index on live rows; keeps the name,
--                                                   which the application reads from a refused insert.
--   backup_sources_organization_id_resource_id_uk   now partial on live rows, case still ignored; keeps the
--                                                   name, which the application reads from a refused insert.
--   backup_sources_organization_id_idx              the organization_id foreign key, which the partial resource
--                                                   index no longer serves for deleted rows.

-- =====================================================
-- 1. Add the deleted columns
-- =====================================================

ALTER TABLE kazan.backup_sources
    ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE kazan.backup_runs
    ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE;

-- =====================================================
-- 2. Let a deleted source lose its connection
-- =====================================================

ALTER TABLE kazan.backup_sources
    ALTER COLUMN connection_id DROP NOT NULL;

ALTER TABLE kazan.backup_sources
    DROP CONSTRAINT backup_sources_connection_id_fk;

ALTER TABLE kazan.backup_sources
    ADD CONSTRAINT backup_sources_connection_id_fk FOREIGN KEY (connection_id) REFERENCES shrine.azure_connections (id) ON DELETE SET NULL;

ALTER TABLE kazan.backup_sources
    ADD CONSTRAINT backup_sources_connection_id_ck CHECK (deleted OR connection_id IS NOT NULL);

-- =====================================================
-- 3. Limit the unique keys to live sources
-- =====================================================

ALTER TABLE kazan.backup_sources
    DROP CONSTRAINT backup_sources_organization_id_name_uk;

DROP INDEX kazan.backup_sources_organization_id_resource_id_uk;

CREATE UNIQUE INDEX backup_sources_organization_id_name_uk ON kazan.backup_sources USING btree (organization_id, name) WHERE deleted = FALSE;
CREATE UNIQUE INDEX backup_sources_organization_id_resource_id_uk ON kazan.backup_sources USING btree (organization_id, lower(resource_id)) WHERE deleted = FALSE;
CREATE INDEX backup_sources_organization_id_idx ON kazan.backup_sources USING btree (organization_id);
