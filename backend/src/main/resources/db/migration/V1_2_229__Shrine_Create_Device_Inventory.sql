-- Oba Database Schema - Shrine: Create Device Inventory
-- V1_2_229__Shrine_Create_Device_Inventory.sql
--
-- A device inventory row is the latest answer a Mac gave to one kind of
-- inventory command, with the time Ulak read it. kind names the command:
-- DEVICE_INFORMATION (model, serial number, macOS version and build, name) and
-- SECURITY_INFO (FileVault, firewall and System Integrity Protection state).
--
-- data holds only an allowlist of named fields per kind, never the raw answer:
-- a SecurityInfo answer also carries the escrowed FileVault recovery key and
-- the Mac's tokens, which must never land in a table every device read
-- returns. A newer answer replaces the row of its kind, so the table holds the
-- device's current state and collected_at says how old it is.
--
-- Delete rules, all ON DELETE CASCADE. A device is soft deleted, so these rows
-- are only removed with their organization. The composite key
-- (device_id, organization_id) makes it impossible to file an answer under a
-- device of another organization.
--
-- Indexes and constraints:
--   device_inventory_device_id_kind_uk: one row per device and kind; the
--     backstop if two answers of one Mac are ever stored without the
--     device-row lock.
--   device_inventory_id_organization_id_uk: id is already unique; this is the
--     target of later composite foreign keys.
--   device_inventory_organization_id_idx and
--     device_inventory_device_id_organization_id_idx: serve the foreign keys
--     and the cascades.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_device_inventory_kind_enum AS ENUM ('DEVICE_INFORMATION', 'SECURITY_INFO');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.device_inventory (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    kind shrine_device_inventory_kind_enum NOT NULL,
    data JSONB NOT NULL,
    collected_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_inventory_pk PRIMARY KEY (id),
    CONSTRAINT device_inventory_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_inventory_device_id_organization_id_fk FOREIGN KEY (device_id, organization_id)
        REFERENCES shrine.devices (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_inventory_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT device_inventory_device_id_kind_uk UNIQUE (device_id, kind)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX device_inventory_organization_id_idx
    ON shrine.device_inventory USING btree (organization_id);

CREATE INDEX device_inventory_device_id_organization_id_idx
    ON shrine.device_inventory USING btree (device_id, organization_id);
