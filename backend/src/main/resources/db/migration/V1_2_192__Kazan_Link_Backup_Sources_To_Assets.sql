-- Oba Database Schema - Kazan: Link Backup Sources To Assets
-- V1_2_192__Kazan_Link_Backup_Sources_To_Assets.sql
--
-- A backup source points to the compliance asset (a discovered PostgreSQL server or storage
-- account) it protects, so the asset is the only source of truth for the Azure resource id and
-- the runs of a source prove that asset's backup. The old resource columns stay for the sources
-- discovery has not matched yet; a later migration requires an asset and drops them.
--
-- Changes:
--   backup_sources.asset_id       new, the asset the source reads; null for a source not matched yet.
--   backup_sources               resource_id, subscription_id, resource_group and resource_name become
--                                 nullable; backup_sources_asset_or_resource_ck requires either the asset
--                                 or all four of them.
--   backup_sources               every row, deleted ones included, gets the asset of its organization whose
--                                 external_id is the lower case resource id and whose resource_type matches
--                                 the system (AZURE_POSTGRESQL_FLEXIBLE to AZURE_POSTGRESQL_SERVER,
--                                 AZURE_STORAGE_BLOB to AZURE_STORAGE_ACCOUNT), in any status or review state.
--                                 The number of live sources left without an asset is raised as a notice.
--                                 When two live sources would get the same asset, the oldest keeps it.
--
-- Delete rules:
--   backup_sources_asset_id_organization_id_fk ON DELETE NO ACTION: an asset a source points to cannot be
--     deleted, soft deleted sources included, and a source can never point to the asset of another
--     organization. NO ACTION rather than RESTRICT, so an organization delete, which cascades to both
--     tables, is checked only at the end of the statement. It targets
--     compliance_assets_id_organization_id_uk, which already exists.
--
-- Indexes:
--   backup_sources_asset_id_idx     the asset_id foreign key, and the sources of an asset when it is deleted.
--   backup_sources_asset_id_uk      one live source per asset; partial, as an unmatched source has none.
--   backup_sources_organization_id_resource_id_uk stays, for the sources not matched yet.

-- =====================================================
-- 1. Asset column and constraints
-- =====================================================

ALTER TABLE kazan.backup_sources
    ADD COLUMN asset_id UUID NULL;

ALTER TABLE kazan.backup_sources
    ALTER COLUMN resource_id DROP NOT NULL,
    ALTER COLUMN subscription_id DROP NOT NULL,
    ALTER COLUMN resource_group DROP NOT NULL,
    ALTER COLUMN resource_name DROP NOT NULL;

ALTER TABLE kazan.backup_sources
    ADD CONSTRAINT backup_sources_asset_or_resource_ck CHECK (
        asset_id IS NOT NULL
        OR (resource_id IS NOT NULL AND subscription_id IS NOT NULL
            AND resource_group IS NOT NULL AND resource_name IS NOT NULL)),
    ADD CONSTRAINT backup_sources_asset_id_organization_id_fk FOREIGN KEY (asset_id, organization_id)
        REFERENCES kazan.compliance_assets (id, organization_id) ON DELETE NO ACTION;

-- =====================================================
-- 2. Backfill the asset of every source
-- =====================================================

WITH matches AS (
    SELECT s.id AS source_id,
           a.id AS asset_id,
           s.deleted,
           ROW_NUMBER() OVER (PARTITION BY a.id, s.deleted ORDER BY s.created_at, s.id) AS position
    FROM kazan.backup_sources s
    JOIN kazan.compliance_assets a
      ON a.organization_id = s.organization_id
     AND a.external_id = lower(btrim(s.resource_id))
     AND a.resource_type::text = CASE s.system::text
            WHEN 'AZURE_POSTGRESQL_FLEXIBLE' THEN 'AZURE_POSTGRESQL_SERVER'
            WHEN 'AZURE_STORAGE_BLOB' THEN 'AZURE_STORAGE_ACCOUNT'
        END
)
UPDATE kazan.backup_sources s
SET asset_id = m.asset_id
FROM matches m
WHERE s.id = m.source_id
  AND (m.deleted OR m.position = 1);

DO $$
DECLARE
    unmatched BIGINT;
BEGIN
    SELECT count(*) INTO unmatched FROM kazan.backup_sources WHERE deleted = FALSE AND asset_id IS NULL;
    RAISE NOTICE 'V1_2_192: % live backup sources have no matching compliance asset', unmatched;
END
$$;

-- =====================================================
-- 3. Indexes
-- =====================================================

CREATE INDEX backup_sources_asset_id_idx ON kazan.backup_sources USING btree (asset_id);
CREATE UNIQUE INDEX backup_sources_asset_id_uk ON kazan.backup_sources USING btree (asset_id)
    WHERE deleted = FALSE AND asset_id IS NOT NULL;
