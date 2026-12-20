-- Oba Database Schema - Shrine: Create Apple Credential Warnings
-- V1_2_233__Shrine_Create_Apple_Credential_Warnings.sql
--
-- An Apple credential warning records that the OWNERs and ADMINs of an organization were emailed
-- that a credential of its Apple connection ends soon or has ended. The daily check reports an
-- ending credential every day; the unique key lets each warning go out once per credential, end
-- date and threshold, also after a restart or when two instances run the check. A renewed
-- credential has a new end date and is warned about again when it nears its end.
--
-- Columns:
--   credential  the credential's name in AppleExpiringCredential (APNS_CERTIFICATE, ABM_TOKEN, ...).
--   not_after  the end date the warning was about.
--   threshold_days  30 or 7 days before the end, or 0 once it has ended.
--
-- The warning email needs its own outbox event type and email template type, added here.
--
-- Delete rules: both foreign keys cascade, as a warning means nothing without its connection.
--
-- Indexes:
--   apple_credential_warnings_uk serves the connection foreign key with its leading column.
--   apple_credential_warnings_organization_id_idx serves the organization foreign key.

-- =====================================================
-- 1. Extend types
-- =====================================================

ALTER TYPE shrine_outbox_event_type_enum ADD VALUE IF NOT EXISTS 'ULAK_APPLE_CREDENTIAL_EMAIL';
ALTER TYPE shrine_notification_email_template_type_enum ADD VALUE IF NOT EXISTS 'APPLE_CREDENTIAL_ENDING';

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.apple_credential_warnings (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    connection_id UUID NOT NULL,
    credential VARCHAR(32) NOT NULL,
    not_after TIMESTAMP WITH TIME ZONE NOT NULL,
    threshold_days INTEGER NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT apple_credential_warnings_pk PRIMARY KEY (id),
    CONSTRAINT apple_credential_warnings_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT apple_credential_warnings_connection_id_fk FOREIGN KEY (connection_id)
        REFERENCES shrine.apple_connections (id) ON DELETE CASCADE,
    CONSTRAINT apple_credential_warnings_threshold_days_ck CHECK (threshold_days >= 0),
    CONSTRAINT apple_credential_warnings_uk UNIQUE (connection_id, credential, not_after, threshold_days)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX apple_credential_warnings_organization_id_idx
    ON shrine.apple_credential_warnings USING btree (organization_id);
