-- Oba Database Schema - Shrine: Create Device Baselines
-- V1_2_235__Shrine_Create_Device_Baselines.sql
--
-- A device baseline holds the security settings every Mac of an organization is held to. An
-- organization has at most one row; without a row the defaults of DeviceBaselineConstant apply,
-- so reading the baseline never writes. Kazan's device rules take their parameters from it.
--
-- Columns:
--   filevault_required  whether the Macs must enforce FileVault.
--   firewall_enabled  whether the Macs must enforce the application firewall.
--   screen_lock_seconds  idle seconds before the screen locks, 60 to 3600.
--   minimum_password_length  the shortest local password, 8 to 64 characters.
--   update_deadline_days  days a Mac may stay behind a new security release, 1 to 30.
--   minimum_macos_version  the lowest macOS version accepted, such as 14.0.
--   updated_by_user_id  who last changed the baseline; null once that user is gone.
--
-- The checks repeat the bounds of the baseline request, so no write path can store a value the
-- request would refuse.
--
-- Delete rules: the organization cascades, as a baseline means nothing without it; the user is
-- set to null, as the baseline outlives the person who changed it.
--
-- Indexes:
--   device_baselines_organization_id_uk serves the organization foreign key.
--   device_baselines_updated_by_user_id_idx serves the user foreign key.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.device_baselines (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    filevault_required BOOLEAN NOT NULL,
    firewall_enabled BOOLEAN NOT NULL,
    screen_lock_seconds INTEGER NOT NULL,
    minimum_password_length INTEGER NOT NULL,
    update_deadline_days INTEGER NOT NULL,
    minimum_macos_version VARCHAR(8) NOT NULL,
    updated_by_user_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_baselines_pk PRIMARY KEY (id),
    CONSTRAINT device_baselines_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_baselines_updated_by_user_id_fk FOREIGN KEY (updated_by_user_id)
        REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT device_baselines_organization_id_uk UNIQUE (organization_id),
    CONSTRAINT device_baselines_screen_lock_seconds_ck CHECK (screen_lock_seconds BETWEEN 60 AND 3600),
    CONSTRAINT device_baselines_minimum_password_length_ck CHECK (minimum_password_length BETWEEN 8 AND 64),
    CONSTRAINT device_baselines_update_deadline_days_ck CHECK (update_deadline_days BETWEEN 1 AND 30),
    CONSTRAINT device_baselines_minimum_macos_version_ck
        CHECK (minimum_macos_version ~ '^[0-9]{1,2}(\.[0-9]{1,2}){1,2}$')
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX device_baselines_updated_by_user_id_idx
    ON shrine.device_baselines USING btree (updated_by_user_id);
