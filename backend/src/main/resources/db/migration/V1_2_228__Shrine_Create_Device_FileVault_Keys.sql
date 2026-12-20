-- Oba Database Schema - Shrine: Create Device FileVault Keys
-- V1_2_228__Shrine_Create_Device_FileVault_Keys.sql
--
-- A device FileVault key is the personal recovery key a Mac escrowed with Ulak.
-- The Mac encrypts the key to the organization's FileVault escrow certificate
-- and sends it as CMS; the CMS is stored as received and wrapped once more with
-- the application encryption key, so the plain recovery key is never written.
--
-- A Mac has one current key: the row with superseded_at NULL. A rotated key
-- marks the previous row superseded and keeps it, so the history of escrowed
-- keys stays with the device; no path deletes a row on its own.
--
-- Delete rules, all ON DELETE CASCADE. A device is soft deleted, so these rows
-- are only removed with their organization. The composite key
-- (device_id, organization_id) makes it impossible to file a key under a device
-- of another organization.
--
-- Indexes and constraints:
--   device_filevault_keys_device_id_current_uk: at most one current key per
--     device; the backstop if a rotation ever skips the device-row lock.
--   device_filevault_keys_id_organization_id_uk: id is already unique; this is
--     the target of later composite foreign keys.
--   device_filevault_keys_superseded_at_ck: a key is superseded only after it
--     was escrowed.
--   device_filevault_keys_organization_id_idx and
--     device_filevault_keys_device_id_organization_id_idx: serve the foreign
--     keys and the cascades.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.device_filevault_keys (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    recovery_key_cms_encrypted TEXT NOT NULL,
    escrowed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    superseded_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_filevault_keys_pk PRIMARY KEY (id),
    CONSTRAINT device_filevault_keys_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_filevault_keys_device_id_organization_id_fk FOREIGN KEY (device_id, organization_id)
        REFERENCES shrine.devices (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_filevault_keys_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT device_filevault_keys_superseded_at_ck
        CHECK (superseded_at IS NULL OR superseded_at >= escrowed_at)
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE UNIQUE INDEX device_filevault_keys_device_id_current_uk
    ON shrine.device_filevault_keys (device_id)
    WHERE superseded_at IS NULL;

CREATE INDEX device_filevault_keys_organization_id_idx
    ON shrine.device_filevault_keys USING btree (organization_id);

CREATE INDEX device_filevault_keys_device_id_organization_id_idx
    ON shrine.device_filevault_keys USING btree (device_id, organization_id);
