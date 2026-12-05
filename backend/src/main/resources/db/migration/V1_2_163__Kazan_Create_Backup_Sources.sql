-- Oba Database Schema - Kazan Create Backup Sources
-- V1_2_163__Kazan_Create_Backup_Sources.sql
--
-- kazan.backup_sources holds the databases whose backups an organization follows
-- in Kazan: today a PostgreSQL Flexible Server in the organization's Azure, read
-- through one of its Azure connections. Oba never writes to Azure: retention,
-- geo-redundancy, the earliest restore point and the latest backup are copied
-- from Azure by a sync, and status tells how fresh the latest backup is
-- (PENDING before the first sync, HEALTHY, STALE, or FAILING when the last sync
-- was refused). last_error keeps an Oba error code only, never Azure's text.
-- kazan.backup_runs holds every backup a sync has seen, one row per Azure backup
-- name. Runs are only inserted: a run Azure no longer lists, because its
-- retention dropped it, stays in Oba.
--
-- Delete rules: deleting an organization deletes its sources and runs, and
-- deleting a source deletes its runs (ON DELETE CASCADE). A connection that a
-- source still uses cannot be deleted (ON DELETE RESTRICT); the connection
-- delete answers that with 409 AZR_STA_002. Deleting the user who created a
-- source keeps the source and clears created_by_id (ON DELETE SET NULL).
--
-- Indexes:
--   backup_sources_organization_id_resource_id_uk  one source per resource and organization, case ignored as Azure
--                                                  treats resource ids; serves the organization_id foreign key.
--   backup_sources_organization_id_name_uk         one display name per organization.
--   backup_sources_connection_id_idx               foreign key, and the in-use check of a connection delete.
--   backup_sources_created_by_id_idx               foreign key.
--   backup_runs_source_id_external_name_uk         a backup is stored once per source; serves the source_id
--                                                  foreign key.
--   backup_runs_source_id_completed_at_idx         the runs of one source, newest first, and its latest backup.
--   backup_runs_organization_id_completed_at_idx   the runs of an organization, newest first; serves the
--                                                  organization_id foreign key.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_backup_system_enum AS ENUM ('AZURE_POSTGRESQL_FLEXIBLE');

CREATE TYPE kazan_backup_source_status_enum AS ENUM ('PENDING', 'HEALTHY', 'STALE', 'FAILING');

CREATE TYPE kazan_backup_run_kind_enum AS ENUM ('FULL', 'ON_DEMAND', 'OTHER');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kazan.backup_sources (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    connection_id UUID NOT NULL,
    system kazan_backup_system_enum NOT NULL,
    resource_id VARCHAR(1024) NOT NULL,
    subscription_id UUID NOT NULL,
    resource_group VARCHAR(255) NOT NULL,
    server_name VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    status kazan_backup_source_status_enum NOT NULL DEFAULT 'PENDING',
    retention_days INTEGER NULL,
    geo_redundant BOOLEAN NULL,
    earliest_restore_at TIMESTAMP WITH TIME ZONE NULL,
    last_backup_at TIMESTAMP WITH TIME ZONE NULL,
    last_synced_at TIMESTAMP WITH TIME ZONE NULL,
    last_error VARCHAR(255) NULL,
    created_by_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT backup_sources_pk PRIMARY KEY (id),
    CONSTRAINT backup_sources_organization_id_name_uk UNIQUE (organization_id, name),
    CONSTRAINT backup_sources_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT backup_sources_connection_id_fk FOREIGN KEY (connection_id) REFERENCES shrine.azure_connections (id) ON DELETE RESTRICT,
    CONSTRAINT backup_sources_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT backup_sources_retention_days_ck CHECK (retention_days IS NULL OR retention_days >= 0)
);

CREATE TABLE kazan.backup_runs (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    source_id UUID NOT NULL,
    external_name VARCHAR(255) NOT NULL,
    kind kazan_backup_run_kind_enum NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    synced_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT backup_runs_pk PRIMARY KEY (id),
    CONSTRAINT backup_runs_source_id_external_name_uk UNIQUE (source_id, external_name),
    CONSTRAINT backup_runs_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT backup_runs_source_id_fk FOREIGN KEY (source_id) REFERENCES kazan.backup_sources (id) ON DELETE CASCADE
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX backup_sources_organization_id_resource_id_uk ON kazan.backup_sources USING btree (organization_id, lower(resource_id));
CREATE INDEX backup_sources_connection_id_idx ON kazan.backup_sources USING btree (connection_id);
CREATE INDEX backup_sources_created_by_id_idx ON kazan.backup_sources USING btree (created_by_id);
CREATE INDEX backup_runs_source_id_completed_at_idx ON kazan.backup_runs USING btree (source_id, completed_at DESC);
CREATE INDEX backup_runs_organization_id_completed_at_idx ON kazan.backup_runs USING btree (organization_id, completed_at DESC);
