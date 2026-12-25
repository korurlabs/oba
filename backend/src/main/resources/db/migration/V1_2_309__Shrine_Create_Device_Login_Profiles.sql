-- Oba Database Schema - Shrine: Create Device Login Profiles
-- V1_2_309__Shrine_Create_Device_Login_Profiles.sql
--
-- The login profile Ulak last sent to each Mac. A profile carries a single-use
-- registration token, so each Mac gets its own. The token itself is never stored
-- here: only when it expires, so a Mac that took the profile too late is sent a
-- new one.
--
-- requested_at is set before the login server is asked for a token. It keeps two
-- runs from asking for the same Mac, and a Mac that failed from being asked for
-- again at once; null while a new profile is wanted and was not asked for. The
-- other columns stay null until a profile was queued; issuer and team_id are the
-- settings it was built from, so changed settings are sent again.
--
-- Constraints, all foreign keys ON DELETE CASCADE inside one organization:
--   device_login_profiles_device_id_uk: one row per Mac.
--   device_login_profiles_last_command_id_uk: a command decides one row.
--   device_login_profiles_sent_ck: the columns of a sent profile are set together.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.device_login_profiles (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    requested_at TIMESTAMP WITH TIME ZONE,
    issuer VARCHAR(512),
    team_id VARCHAR(10),
    token_expires_at TIMESTAMP WITH TIME ZONE,
    last_command_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_login_profiles_pk PRIMARY KEY (id),
    CONSTRAINT device_login_profiles_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_login_profiles_device_id_organization_id_fk FOREIGN KEY (device_id, organization_id)
        REFERENCES shrine.devices (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_login_profiles_last_command_id_organization_id_fk
        FOREIGN KEY (last_command_id, organization_id)
        REFERENCES shrine.device_commands (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_login_profiles_device_id_uk UNIQUE (device_id),
    CONSTRAINT device_login_profiles_last_command_id_uk UNIQUE (last_command_id),
    CONSTRAINT device_login_profiles_sent_ck
        CHECK (num_nonnulls(issuer, team_id, token_expires_at, last_command_id) IN (0, 4))
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX device_login_profiles_organization_id_idx
    ON shrine.device_login_profiles USING btree (organization_id);
