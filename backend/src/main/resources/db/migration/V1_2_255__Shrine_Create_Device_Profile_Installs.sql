-- Oba Database Schema - Shrine: Create Device Profile Installs
-- V1_2_255__Shrine_Create_Device_Profile_Installs.sql
--
-- Where one device profile stands on one Mac: the version last sent
-- (target_version), the version the Mac confirmed (installed_version) and the
-- last InstallProfile or RemoveProfile (last_command_id), whose row keeps Apple's
-- ErrorChain when it failed. An answer to an older command changes nothing.
--
-- Delete rules, all ON DELETE CASCADE; composite keys with organization_id keep
-- every reference inside one organization.
--
-- Indexes and constraints:
--   device_profile_installs_device_id_profile_id_uk: one row per profile and device.
--   device_profile_installs_last_command_id_uk: an answer finds its one row.
--   device_profile_installs_versions_ck: INSTALLED has the target version
--     installed, a pending or failed install has a target, REMOVED has none.
--   device_profile_installs_*_idx: serve the remaining foreign keys.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_device_profile_install_status_enum AS ENUM (
    'INSTALL_PENDING', 'INSTALLED', 'INSTALL_FAILED', 'REMOVE_PENDING', 'REMOVED', 'REMOVE_FAILED'
);

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.device_profile_installs (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    profile_id UUID NOT NULL,
    status shrine_device_profile_install_status_enum NOT NULL,
    target_version INTEGER NULL,
    installed_version INTEGER NULL,
    last_command_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_profile_installs_pk PRIMARY KEY (id),
    CONSTRAINT device_profile_installs_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_profile_installs_device_id_organization_id_fk FOREIGN KEY (device_id, organization_id)
        REFERENCES shrine.devices (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_profile_installs_profile_id_organization_id_fk FOREIGN KEY (profile_id, organization_id)
        REFERENCES shrine.device_profiles (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_profile_installs_last_command_id_organization_id_fk
        FOREIGN KEY (last_command_id, organization_id)
        REFERENCES shrine.device_commands (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_profile_installs_device_id_profile_id_uk UNIQUE (device_id, profile_id),
    CONSTRAINT device_profile_installs_last_command_id_uk UNIQUE (last_command_id),
    CONSTRAINT device_profile_installs_versions_ck CHECK (
        (status <> 'INSTALLED' OR (installed_version IS NOT NULL AND installed_version = target_version))
        AND (status NOT IN ('INSTALL_PENDING', 'INSTALL_FAILED') OR target_version IS NOT NULL)
        AND (status <> 'REMOVED' OR installed_version IS NULL)
    )
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX device_profile_installs_organization_id_idx
    ON shrine.device_profile_installs USING btree (organization_id);

CREATE INDEX device_profile_installs_device_id_organization_id_idx
    ON shrine.device_profile_installs USING btree (device_id, organization_id);

CREATE INDEX device_profile_installs_profile_id_organization_id_idx
    ON shrine.device_profile_installs USING btree (profile_id, organization_id);
