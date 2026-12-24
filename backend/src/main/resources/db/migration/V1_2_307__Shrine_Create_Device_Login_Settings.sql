-- Oba Database Schema - Shrine: Create Device Login Settings
-- V1_2_307__Shrine_Create_Device_Login_Settings.sql
--
-- Where the people of an organization sign in on their Macs: the issuer of the
-- login server and the Apple team that signs the login app. An organization
-- without a row gets no login profile on its Macs. No secret is stored here.
-- An OWNER replaces the settings as a whole, so each row carries an optimistic
-- locking version that a change must send back. A row starts at 1, because 0
-- is the version an organization without a row sends.
--
-- Constraints:
--   device_login_settings_organization_id_uk: one row per organization; serves
--     the foreign key, ON DELETE CASCADE.
--   device_login_settings_issuer_ck: a Mac signs in over HTTPS only.
--   device_login_settings_team_id_ck: ten uppercase letters or digits, as Apple
--     issues them.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.device_login_settings (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    issuer VARCHAR(512) NOT NULL,
    team_id VARCHAR(10) NOT NULL,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_login_settings_pk PRIMARY KEY (id),
    CONSTRAINT device_login_settings_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_login_settings_organization_id_uk UNIQUE (organization_id),
    CONSTRAINT device_login_settings_issuer_ck CHECK (issuer LIKE 'https://%'),
    CONSTRAINT device_login_settings_team_id_ck CHECK (team_id ~ '^[A-Z0-9]{10}$')
);
