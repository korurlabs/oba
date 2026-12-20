-- Oba Database Schema - Shrine: Create Device Secret Reveals
-- V1_2_230__Shrine_Create_Device_Secret_Reveals.sql
--
-- A device secret reveal records that an organization OWNER read a secret of a
-- Mac, such as its FileVault recovery key. The row holds who read which kind of
-- secret of which device and when, never the secret itself; the reason is kept
-- in the audit log. The rows of the last hour are the organization's reveal
-- budget, so a stolen OWNER session reads only a few secrets an hour.
--
-- The reveal email to every OWNER needs its own outbox event type and email
-- template type, added here.
--
-- Delete rules: the organization and device foreign keys cascade, as a device
-- is soft deleted and its rows only leave with the organization. The revealing
-- user is RESTRICT, as users are soft deleted and the trail must keep its actor.
--
-- Indexes:
--   device_secret_reveals_organization_id_revealed_at_idx: counts the
--     organization's reveals of the last hour.
--   device_secret_reveals_device_id_organization_id_idx and
--   device_secret_reveals_revealed_by_user_id_idx: serve the foreign keys.

-- =====================================================
-- 1. Create types
-- =====================================================

CREATE TYPE shrine_device_secret_kind_enum AS ENUM ('FILEVAULT_KEY', 'LOCK_PIN');

ALTER TYPE shrine_outbox_event_type_enum ADD VALUE IF NOT EXISTS 'ULAK_DEVICE_OWNER_EMAIL';
ALTER TYPE shrine_notification_email_template_type_enum ADD VALUE IF NOT EXISTS 'DEVICE_FILEVAULT_KEY_REVEALED';

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.device_secret_reveals (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    kind shrine_device_secret_kind_enum NOT NULL,
    revealed_by_user_id UUID NOT NULL,
    revealed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_secret_reveals_pk PRIMARY KEY (id),
    CONSTRAINT device_secret_reveals_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_secret_reveals_device_id_organization_id_fk FOREIGN KEY (device_id, organization_id)
        REFERENCES shrine.devices (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_secret_reveals_revealed_by_user_id_fk FOREIGN KEY (revealed_by_user_id)
        REFERENCES shrine.users (id) ON DELETE RESTRICT
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX device_secret_reveals_organization_id_revealed_at_idx
    ON shrine.device_secret_reveals USING btree (organization_id, revealed_at);

CREATE INDEX device_secret_reveals_device_id_organization_id_idx
    ON shrine.device_secret_reveals USING btree (device_id, organization_id);

CREATE INDEX device_secret_reveals_revealed_by_user_id_idx
    ON shrine.device_secret_reveals USING btree (revealed_by_user_id);
