-- Oba Database Schema - Kazan: Backup Vault Sources
-- V1_2_185__Kazan_Backup_Vault_Sources.sql
--
-- Kazan follows storage accounts backed up by an Azure Backup vault next to PostgreSQL
-- servers. A source stays the protected resource (never the vault); the vault is a row of
-- its own, kept only while it has a live source, so a job can discover new backup instances.
--
-- Changes:
--   backup_sources.status    STALE splits into NEEDS_ATTENTION (a backup exists) and NO_BACKUPS
--                            (last_backup_at is null); new status_reason says why a status holds.
--   backup_runs.kind         becomes started_by (SCHEDULED, MANUAL): FULL and OTHER become
--                            SCHEDULED, ON_DEMAND becomes MANUAL. A run now has a status; existing
--                            rows are COMPLETED. completed_at becomes finished_at (null while in
--                            progress) and a run gets started_at, duration_seconds and error_code.
--   backup_sources           server_name becomes resource_name; nullable settings copied from the
--                            vault, null for PostgreSQL sources.
--   backup_vaults            new, the vault a source is backed up by.
--   backup_source_containers new, the containers of a storage account source.
--
-- Delete rules:
--   backup_vaults_organization_id_fk ON DELETE CASCADE: deleting an organization deletes its vaults.
--   backup_vaults_connection_id_fk ON DELETE RESTRICT: a connection that a followed vault still uses
--     cannot be deleted. A vault exists only while a live source uses the connection, as for sources.
--   backup_vaults_created_by_id_fk ON DELETE SET NULL: deleting the user keeps the vault.
--   backup_sources_vault_id_fk ON DELETE SET NULL: deleting a vault keeps its sources, which stay
--     followed and synced by the backup instance id.
--   backup_source_containers_organization_id_fk and backup_source_containers_source_id_fk
--     ON DELETE CASCADE: containers are replaced with each sync and go with their organization
--     or hard deleted source. A soft deleted source keeps its containers.
--
-- Indexes:
--   backup_runs_source_id_started_at_idx          the runs of one source, newest start first (replaces
--                                                 the completed_at index; a run in progress has no finish).
--   backup_runs_organization_id_started_at_idx    the runs of an organization, newest start first; serves
--                                                 the organization_id foreign key.
--   backup_vaults_organization_id_resource_id_uk  one followed vault per resource and organization, case
--                                                 ignored as Azure treats resource ids; serves the
--                                                 organization_id foreign key.
--   backup_vaults_connection_id_idx               foreign key, and the in-use check of a connection delete.
--   backup_vaults_created_by_id_idx               foreign key.
--   backup_sources_vault_id_idx                   foreign key, and the live sources of a vault when one is deleted.
--   backup_sources_backup_instance_id_idx         finds the source a discovered backup instance belongs to,
--                                                 deleted sources included; partial, as PostgreSQL sources have none.
--   backup_source_containers_source_id_name_uk    one row per container and source; serves the source_id
--                                                 foreign key.
--   backup_source_containers_organization_id_idx  the organization_id foreign key.

-- =====================================================
-- 1. Source status: STALE splits in two
-- =====================================================

ALTER TABLE kazan.backup_sources
    ALTER COLUMN status DROP DEFAULT;

ALTER TYPE kazan_backup_source_status_enum RENAME TO kazan_backup_source_status_enum_old;

CREATE TYPE kazan_backup_source_status_enum AS ENUM ('PENDING', 'HEALTHY', 'NEEDS_ATTENTION', 'NO_BACKUPS', 'FAILING');

ALTER TABLE kazan.backup_sources
    ALTER COLUMN status TYPE kazan_backup_source_status_enum
    USING (CASE
        WHEN status::text = 'STALE' AND last_backup_at IS NULL THEN 'NO_BACKUPS'
        WHEN status::text = 'STALE' THEN 'NEEDS_ATTENTION'
        ELSE status::text
    END)::kazan_backup_source_status_enum;

ALTER TABLE kazan.backup_sources
    ALTER COLUMN status SET DEFAULT 'PENDING';

DROP TYPE kazan_backup_source_status_enum_old;

-- =====================================================
-- 2. Source status reason
-- =====================================================

CREATE TYPE kazan_backup_source_status_reason_enum AS ENUM (
    'NOT_CHECKED', 'RECENT_BACKUP', 'NO_BACKUPS', 'LAST_RUN_FAILED', 'LAST_BACKUP_TOO_OLD',
    'PROTECTION_OFF', 'CONTAINER_NOT_COVERED', 'CHECK_FAILED');

ALTER TABLE kazan.backup_sources
    ADD COLUMN status_reason kazan_backup_source_status_reason_enum NOT NULL DEFAULT 'NOT_CHECKED';

UPDATE kazan.backup_sources SET status_reason = 'RECENT_BACKUP' WHERE status = 'HEALTHY';
UPDATE kazan.backup_sources SET status_reason = 'LAST_BACKUP_TOO_OLD' WHERE status = 'NEEDS_ATTENTION';
UPDATE kazan.backup_sources SET status_reason = 'NO_BACKUPS' WHERE status = 'NO_BACKUPS';
UPDATE kazan.backup_sources SET status_reason = 'CHECK_FAILED' WHERE status = 'FAILING';

-- =====================================================
-- 3. Run kind becomes started by
-- =====================================================

CREATE TYPE kazan_backup_run_started_by_enum AS ENUM ('SCHEDULED', 'MANUAL');

ALTER TABLE kazan.backup_runs
    ALTER COLUMN kind TYPE kazan_backup_run_started_by_enum
    USING (CASE
        WHEN kind::text = 'ON_DEMAND' THEN 'MANUAL'
        ELSE 'SCHEDULED'
    END)::kazan_backup_run_started_by_enum;

ALTER TABLE kazan.backup_runs
    RENAME COLUMN kind TO started_by;

DROP TYPE kazan_backup_run_kind_enum;

-- =====================================================
-- 4. Run status
-- =====================================================

CREATE TYPE kazan_backup_run_status_enum AS ENUM ('IN_PROGRESS', 'COMPLETED', 'FAILED');

ALTER TABLE kazan.backup_runs
    ADD COLUMN status kazan_backup_run_status_enum NOT NULL DEFAULT 'COMPLETED';

ALTER TABLE kazan.backup_runs
    ALTER COLUMN status DROP DEFAULT;

-- =====================================================
-- 5. Run times, duration and error
-- =====================================================

ALTER TABLE kazan.backup_runs
    RENAME COLUMN completed_at TO finished_at;

ALTER TABLE kazan.backup_runs
    ALTER COLUMN finished_at DROP NOT NULL;

ALTER TABLE kazan.backup_runs
    ADD COLUMN started_at TIMESTAMP WITH TIME ZONE NULL;

UPDATE kazan.backup_runs SET started_at = finished_at;

ALTER TABLE kazan.backup_runs
    ALTER COLUMN started_at SET NOT NULL;

ALTER TABLE kazan.backup_runs
    ADD COLUMN duration_seconds BIGINT NULL,
    ADD COLUMN error_code VARCHAR(255) NULL,
    ADD CONSTRAINT backup_runs_duration_seconds_ck CHECK (duration_seconds IS NULL OR duration_seconds >= 0),
    ADD CONSTRAINT backup_runs_finished_at_ck CHECK (status <> 'COMPLETED' OR finished_at IS NOT NULL);

DROP INDEX kazan.backup_runs_source_id_completed_at_idx;
DROP INDEX kazan.backup_runs_organization_id_completed_at_idx;

CREATE INDEX backup_runs_source_id_started_at_idx ON kazan.backup_runs USING btree (source_id, started_at DESC);
CREATE INDEX backup_runs_organization_id_started_at_idx ON kazan.backup_runs USING btree (organization_id, started_at DESC);

-- =====================================================
-- 6. Backup vaults
-- =====================================================

CREATE TABLE kazan.backup_vaults (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    connection_id UUID NOT NULL,
    resource_id VARCHAR(1024) NOT NULL,
    subscription_id UUID NOT NULL,
    resource_group VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    last_discovered_at TIMESTAMP WITH TIME ZONE NULL,
    last_error VARCHAR(255) NULL,
    created_by_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT backup_vaults_pk PRIMARY KEY (id),
    CONSTRAINT backup_vaults_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT backup_vaults_connection_id_fk FOREIGN KEY (connection_id) REFERENCES shrine.azure_connections (id) ON DELETE RESTRICT,
    CONSTRAINT backup_vaults_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL
);

CREATE UNIQUE INDEX backup_vaults_organization_id_resource_id_uk ON kazan.backup_vaults USING btree (organization_id, lower(resource_id));
CREATE INDEX backup_vaults_connection_id_idx ON kazan.backup_vaults USING btree (connection_id);
CREATE INDEX backup_vaults_created_by_id_idx ON kazan.backup_vaults USING btree (created_by_id);

-- =====================================================
-- 7. Backup source settings
-- =====================================================

ALTER TABLE kazan.backup_sources
    RENAME COLUMN server_name TO resource_name;

ALTER TABLE kazan.backup_sources
    ADD COLUMN vault_id UUID NULL,
    ADD COLUMN backup_instance_id VARCHAR(1024) NULL,
    ADD COLUMN vault_copy_enabled BOOLEAN NULL,
    ADD COLUMN auto_protect_containers BOOLEAN NULL,
    ADD COLUMN point_in_time_restore_days INTEGER NULL,
    ADD COLUMN versioning_enabled BOOLEAN NULL,
    ADD COLUMN blob_soft_delete_days INTEGER NULL,
    ADD COLUMN container_soft_delete_days INTEGER NULL,
    ADD COLUMN schedule_time TIME NULL,
    ADD COLUMN schedule_period VARCHAR(16) NULL,
    ADD CONSTRAINT backup_sources_vault_id_fk FOREIGN KEY (vault_id) REFERENCES kazan.backup_vaults (id) ON DELETE SET NULL,
    ADD CONSTRAINT backup_sources_point_in_time_restore_days_ck CHECK (point_in_time_restore_days IS NULL OR point_in_time_restore_days >= 0),
    ADD CONSTRAINT backup_sources_blob_soft_delete_days_ck CHECK (blob_soft_delete_days IS NULL OR blob_soft_delete_days >= 0),
    ADD CONSTRAINT backup_sources_container_soft_delete_days_ck CHECK (container_soft_delete_days IS NULL OR container_soft_delete_days >= 0);

CREATE INDEX backup_sources_vault_id_idx ON kazan.backup_sources USING btree (vault_id);
CREATE INDEX backup_sources_backup_instance_id_idx ON kazan.backup_sources USING btree (backup_instance_id) WHERE backup_instance_id IS NOT NULL;

-- =====================================================
-- 8. Backup source containers
-- =====================================================

CREATE TABLE kazan.backup_source_containers (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    source_id UUID NOT NULL,
    name VARCHAR(63) NOT NULL,
    in_vault_copy BOOLEAN NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT backup_source_containers_pk PRIMARY KEY (id),
    CONSTRAINT backup_source_containers_source_id_name_uk UNIQUE (source_id, name),
    CONSTRAINT backup_source_containers_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT backup_source_containers_source_id_fk FOREIGN KEY (source_id) REFERENCES kazan.backup_sources (id) ON DELETE CASCADE
);

CREATE INDEX backup_source_containers_organization_id_idx ON kazan.backup_source_containers USING btree (organization_id);
