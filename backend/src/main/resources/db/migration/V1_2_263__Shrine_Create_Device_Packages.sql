-- Oba Database Schema - Shrine: Create Device Packages
-- V1_2_263__Shrine_Create_Device_Packages.sql
--
-- A signed installer package Ulak installs on the organization's Macs with
-- InstallEnterpriseApplication, such as Company Portal. The package itself stays
-- at its vendor's HTTPS address (package_url); the row pins it by SHA-256 and
-- size and keeps the manifest the Mac receives, so a Mac refuses any other file
-- served at that address. identifier is the bundle identifier of the app the
-- package installs and bundle_version the version it installs.
--
-- device_package_installs names, per Mac and package, the hash last sent and
-- the last InstallEnterpriseApplication (last_command_id), whose row records
-- the Mac's answer and Apple's ErrorChain when it failed.
--
-- Delete rules, all ON DELETE CASCADE; composite keys with organization_id keep
-- every reference inside one organization.
--
-- Indexes and constraints:
--   device_packages_organization_id_identifier_uk: one package per app; its
--     leading column serves the organization foreign key.
--   device_packages_id_organization_id_uk: target of composite foreign keys.
--   device_packages_package_url_ck: the Mac downloads over HTTPS only.
--   device_packages_package_sha256_ck, device_package_installs_package_sha256_ck:
--     a lowercase hex SHA-256.
--   device_packages_package_size_bytes_ck: a package has content.
--   device_package_installs_device_id_package_id_uk: one row per package and
--     device.
--   device_package_installs_last_command_id_uk: a command decides one row.
--   device_package_installs_*_idx: serve the remaining foreign keys.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.device_packages (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    identifier VARCHAR(255) NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    bundle_version VARCHAR(64) NOT NULL,
    package_url VARCHAR(2048) NOT NULL,
    package_sha256 VARCHAR(64) NOT NULL,
    package_size_bytes BIGINT NOT NULL,
    manifest_plist TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_packages_pk PRIMARY KEY (id),
    CONSTRAINT device_packages_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_packages_organization_id_identifier_uk UNIQUE (organization_id, identifier),
    CONSTRAINT device_packages_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT device_packages_package_url_ck CHECK (package_url LIKE 'https://%'),
    CONSTRAINT device_packages_package_sha256_ck CHECK (package_sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT device_packages_package_size_bytes_ck CHECK (package_size_bytes > 0)
);

CREATE TABLE shrine.device_package_installs (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    package_id UUID NOT NULL,
    package_sha256 VARCHAR(64) NOT NULL,
    last_command_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_package_installs_pk PRIMARY KEY (id),
    CONSTRAINT device_package_installs_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_package_installs_device_id_organization_id_fk FOREIGN KEY (device_id, organization_id)
        REFERENCES shrine.devices (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_package_installs_package_id_organization_id_fk FOREIGN KEY (package_id, organization_id)
        REFERENCES shrine.device_packages (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_package_installs_last_command_id_organization_id_fk
        FOREIGN KEY (last_command_id, organization_id)
        REFERENCES shrine.device_commands (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_package_installs_device_id_package_id_uk UNIQUE (device_id, package_id),
    CONSTRAINT device_package_installs_last_command_id_uk UNIQUE (last_command_id),
    CONSTRAINT device_package_installs_package_sha256_ck CHECK (package_sha256 ~ '^[0-9a-f]{64}$')
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX device_package_installs_organization_id_idx
    ON shrine.device_package_installs USING btree (organization_id);

CREATE INDEX device_package_installs_device_id_organization_id_idx
    ON shrine.device_package_installs USING btree (device_id, organization_id);

CREATE INDEX device_package_installs_package_id_organization_id_idx
    ON shrine.device_package_installs USING btree (package_id, organization_id);
