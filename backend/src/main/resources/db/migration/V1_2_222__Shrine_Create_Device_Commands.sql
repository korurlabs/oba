-- Oba Database Schema - Shrine: Create Device Commands
-- V1_2_222__Shrine_Create_Device_Commands.sql
--
-- A device command is one MDM command queued for a Mac, kept after it ends as
-- the device's history; no path deletes a row on its own. Every command
-- belongs to one enrollment: the Mac may answer it only under that identity, a
-- renewal moves open commands to the new one, and a deactivation cancels the
-- open commands of the enrollment it ends. command_uuid is the CommandUUID the
-- Mac answers with, so it is unique across all organizations. Payload, result
-- and lock PIN can carry secrets of the Mac and are only stored encrypted.
--
-- The composite foreign key (enrollment_id, device_id, organization_id) makes
-- it impossible to name an enrollment of another device or organization. It
-- cascades, as enrollments are only removed with their organization; a removed
-- requester is set to NULL so the history stays. The enrollment and status
-- index serves the cascade and the queue of an enrollment, the device index the
-- history newest first.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_device_command_request_type_enum AS ENUM (
    'DEVICE_INFORMATION', 'SECURITY_INFO', 'INSTALLED_APPLICATION_LIST', 'INSTALL_PROFILE', 'REMOVE_PROFILE',
    'INSTALL_ENTERPRISE_APPLICATION', 'DEVICE_LOCK', 'ERASE_DEVICE', 'DEVICE_CONFIGURED', 'DECLARATIVE_MANAGEMENT',
    'ROTATE_FILEVAULT_KEY'
);

CREATE TYPE shrine_device_command_status_enum AS ENUM (
    'QUEUED', 'SENT', 'ACKNOWLEDGED', 'ERROR', 'COMMAND_FORMAT_ERROR', 'NOT_NOW', 'CANCELED', 'EXPIRED'
);

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.device_commands (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    enrollment_id UUID NOT NULL,
    command_uuid UUID NOT NULL,
    request_type shrine_device_command_request_type_enum NOT NULL,
    payload_plist_encrypted TEXT NOT NULL,
    status shrine_device_command_status_enum NOT NULL DEFAULT 'QUEUED',
    result_plist_encrypted TEXT NULL,
    error_chain TEXT NULL,
    lock_pin_encrypted TEXT NULL,
    requested_by_user_id UUID NULL,
    profile_identifier VARCHAR(255) NULL,
    deadline_at TIMESTAMP WITH TIME ZONE NULL,
    overdue_reported_at TIMESTAMP WITH TIME ZONE NULL,
    sent_at TIMESTAMP WITH TIME ZONE NULL,
    completed_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_commands_pk PRIMARY KEY (id),
    CONSTRAINT device_commands_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_commands_enrollment_id_device_id_organization_id_fk
        FOREIGN KEY (enrollment_id, device_id, organization_id)
        REFERENCES shrine.device_enrollments (id, device_id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_commands_requested_by_user_id_fk FOREIGN KEY (requested_by_user_id)
        REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT device_commands_command_uuid_uk UNIQUE (command_uuid),
    CONSTRAINT device_commands_id_organization_id_uk UNIQUE (id, organization_id)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX device_commands_organization_id_idx ON shrine.device_commands USING btree (organization_id);

CREATE INDEX device_commands_enrollment_id_status_idx
    ON shrine.device_commands USING btree (enrollment_id, status);

CREATE INDEX device_commands_device_id_organization_id_created_at_idx
    ON shrine.device_commands USING btree (device_id, organization_id, created_at DESC);

CREATE INDEX device_commands_requested_by_user_id_idx ON shrine.device_commands USING btree (requested_by_user_id)
    WHERE requested_by_user_id IS NOT NULL;
