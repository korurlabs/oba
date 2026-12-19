-- Oba Database Schema - Shrine: Create Devices
-- V1_2_220__Shrine_Create_Devices.sql
--
-- A device is a Mac an organization manages through Ulak. A row is made when
-- the Mac first enrolls, keyed by its serial number; the other inventory
-- columns (udid, model, os_version, os_build, name) stay empty until the Mac
-- reports them and are then kept current by its check-ins.
--
-- owner_user_id is the member who uses the Mac. Only an admin sets it.
-- suggested_owner_email is the owner the Mac itself reports: a suggestion an
-- admin may confirm, never applied by itself, because the Mac's report is not
-- proof of who holds it.
--
-- status: PENDING (an enrollment started and has not completed), ENROLLED
-- (managed and checking in) and UNENROLLED (management ended; the row stays
-- for its history). A device is soft deleted (deleted BOOLEAN), so an
-- organization keeps the record of a Mac it no longer manages.
--
-- Delete rules:
--   devices_organization_id_fk ON DELETE CASCADE: deleting an organization
--     deletes its devices, as it deletes its other rows.
--   devices_owner_user_id_fk ON DELETE SET NULL: deleting a user leaves the
--     Mac managed and without an owner. A deleted user must neither delete the
--     record of a Mac nor block the user's own deletion.
--
-- Indexes and constraints:
--   devices_id_organization_id_uk: id is already unique, so this adds no rule
--     of its own. It is the target of composite foreign keys
--     (device_id, organization_id) of later tables, which make it impossible
--     for a row to name a device of another organization.
--   devices_organization_id_serial_number_uk: a serial number is held by one
--     live device per organization, so an enrollment always finds exactly one
--     row. A soft deleted device frees its serial, so a Mac that comes back is
--     enrolled again as a new device. It starts with organization_id, so it also
--     serves lookups by organization; the cascade on organization_id is served by
--     devices_organization_id_idx, which also covers soft deleted rows.
--   devices_organization_id_idx: the organization_id foreign key.
--   devices_owner_user_id_idx: the owner_user_id foreign key; partial, a device
--     without an owner is never looked up by it.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_device_status_enum AS ENUM ('PENDING', 'ENROLLED', 'UNENROLLED');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.devices (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    serial_number VARCHAR(64) NOT NULL,
    udid VARCHAR(64) NULL,
    model VARCHAR(100) NULL,
    os_version VARCHAR(32) NULL,
    os_build VARCHAR(32) NULL,
    name VARCHAR(255) NULL,
    owner_user_id UUID NULL,
    suggested_owner_email VARCHAR(254) NULL,
    status shrine_device_status_enum NOT NULL DEFAULT 'PENDING',
    last_check_in_at TIMESTAMP WITH TIME ZONE NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT devices_pk PRIMARY KEY (id),
    CONSTRAINT devices_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT devices_owner_user_id_fk FOREIGN KEY (owner_user_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT devices_id_organization_id_uk UNIQUE (id, organization_id)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX devices_organization_id_serial_number_uk
    ON shrine.devices (organization_id, serial_number)
    WHERE deleted = FALSE;

CREATE INDEX devices_organization_id_idx ON shrine.devices USING btree (organization_id);

CREATE INDEX devices_owner_user_id_idx ON shrine.devices USING btree (owner_user_id)
    WHERE owner_user_id IS NOT NULL;
