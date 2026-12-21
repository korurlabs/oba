-- Oba Database Schema - Shrine: Create Device Profiles
-- V1_2_250__Shrine_Create_Device_Profiles.sql
--
-- A configuration profile Ulak installs on the organization's Macs: the profile
-- as written, its SHA-256 and the signed form the Macs receive (a CMS SignedData
-- by the organization's profile signer), so it is signed once for every Mac.
-- identifier is the PayloadIdentifier RemoveProfile uses. A changed payload
-- raises version by one; the same payload saved again keeps it.
--
-- Delete rules: ON DELETE CASCADE with the organization only.
--
-- Indexes and constraints:
--   device_profiles_organization_id_identifier_uk: one profile per identifier;
--     its leading column serves the organization foreign key.
--   device_profiles_id_organization_id_uk: target of composite foreign keys.
--   device_profiles_version_ck: versions start at 1.
--   device_profiles_payload_sha256_ck: a lowercase hex SHA-256.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.device_profiles (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    identifier VARCHAR(255) NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    version INTEGER NOT NULL,
    payload_plist TEXT NOT NULL,
    payload_sha256 VARCHAR(64) NOT NULL,
    signed_profile_base64 TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_profiles_pk PRIMARY KEY (id),
    CONSTRAINT device_profiles_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_profiles_organization_id_identifier_uk UNIQUE (organization_id, identifier),
    CONSTRAINT device_profiles_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT device_profiles_version_ck CHECK (version >= 1),
    CONSTRAINT device_profiles_payload_sha256_ck CHECK (payload_sha256 ~ '^[0-9a-f]{64}$')
);
