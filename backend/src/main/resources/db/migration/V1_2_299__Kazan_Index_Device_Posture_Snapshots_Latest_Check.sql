-- Oba Database Schema - Kazan: Index Device Posture Snapshots by Latest Check
-- V1_2_299__Kazan_Index_Device_Posture_Snapshots_Latest_Check.sql
--
-- The Cloudflare posture request asks for the latest check of each of an organization's Macs, and
-- Cloudflare repeats it for every access decision. The query finds, per snapshot of a requested
-- Mac, the latest check time of that Mac within the organization. With only the organization index
-- every such lookup read all snapshots of the organization, and snapshots are kept as evidence, so
-- the cost grew with the square of the history. The index on (organization_id, device_id,
-- checked_at) serves the outer filter and answers each latest check time from the end of one
-- device's range.
--
-- The new index starts with organization_id, so it also serves the organization foreign key and
-- every organization filter, and the index on organization_id alone is dropped.
--
-- Indexes:
--   compliance_device_posture_snapshots_org_device_checked_idx: the latest check of a
--     device within its organization, and the organization foreign key.

-- =====================================================
-- 1. Create the new index
-- =====================================================

CREATE INDEX IF NOT EXISTS compliance_device_posture_snapshots_org_device_checked_idx
    ON kazan.compliance_device_posture_snapshots USING btree (organization_id, device_id, checked_at);

-- =====================================================
-- 2. Drop the index it makes redundant
-- =====================================================

DROP INDEX IF EXISTS kazan.compliance_device_posture_snapshots_organization_id_idx;
