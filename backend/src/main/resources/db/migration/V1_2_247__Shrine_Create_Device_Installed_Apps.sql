-- Oba Database Schema - Shrine: Create Device Installed Apps
-- V1_2_247__Shrine_Create_Device_Installed_Apps.sql
--
-- A device installed app row is one application a Mac listed in its latest
-- InstalledApplicationList answer, with the time Ulak read the answer. Each
-- answer replaces every row of its device, so the table holds the apps the Mac
-- has now and collected_at says how old the list is. Only the bundle id, the
-- name and the version are kept, the fields an admin reads and that matching
-- installed software against known vulnerabilities needs.
--
-- bundle_id is nullable because a Mac also lists apps without a bundle
-- identifier. version is the version shown to users (ShortVersion), or the
-- build version when the app has none.
--
-- Delete rules, all ON DELETE CASCADE. A device is soft deleted, so these rows
-- are only removed with their organization or replaced by the next answer. The
-- composite key (device_id, organization_id) makes it impossible to file an
-- app under a device of another organization.
--
-- Indexes:
--   device_installed_apps_organization_id_idx: serves the organization foreign
--     key and its cascade.
--   device_installed_apps_device_id_organization_id_idx: serves the device
--     foreign key, the device page's list and the replacement of a list.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.device_installed_apps (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    bundle_id VARCHAR(255),
    name VARCHAR(255) NOT NULL,
    version VARCHAR(64),
    collected_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_installed_apps_pk PRIMARY KEY (id),
    CONSTRAINT device_installed_apps_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_installed_apps_device_id_organization_id_fk FOREIGN KEY (device_id, organization_id)
        REFERENCES shrine.devices (id, organization_id) ON DELETE CASCADE
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX device_installed_apps_organization_id_idx
    ON shrine.device_installed_apps USING btree (organization_id);

CREATE INDEX device_installed_apps_device_id_organization_id_idx
    ON shrine.device_installed_apps USING btree (device_id, organization_id);
