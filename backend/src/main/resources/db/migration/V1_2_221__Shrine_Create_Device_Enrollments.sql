-- Oba Database Schema - Shrine: Create Device Enrollments
-- V1_2_221__Shrine_Create_Device_Enrollments.sql
--
-- A device enrollment is one management identity of a Mac: the certificate it
-- signs every message with. A wiped Mac enrolls again and a certificate is
-- renewed as a new enrollment, so a device keeps a history of enrollments. The
-- row is written PENDING at certificate issuance with the fingerprint and the
-- serial and UDID the Mac attested. push_token and push_magic are secrets of
-- the Mac; the bootstrap token is only ever stored encrypted.
--
-- A device enrollment request is the ClientIdentifier handed to a Mac that asks
-- to enroll, bound to one serial. Only its SHA-256 hash is kept, so a read of
-- the database cannot replay a live value. A renewal request names the ACTIVE
-- enrollment it renews.
--
-- No soft delete column, as BaseEntity has none, and no path deletes a row on
-- its own: an enrollment's history stays, and a request ends by used_at or
-- expires_at.
--
-- Delete rules, all ON DELETE CASCADE. A device is soft deleted, so these rows
-- are only removed with their organization, and every rule below removes rows
-- that delete removes anyway; CASCADE never blocks it, in whatever order the
-- cascades run. The composite keys (device_id, organization_id) and
-- (renews_enrollment_id, [device_id,] organization_id) make it impossible to
-- name a device or renewed enrollment of another organization, or for an
-- enrollment to renew one of another device.
--
-- Indexes and constraints:
--   device_enrollments_identity_certificate_sha256_uk and
--   device_enrollment_requests_client_identifier_sha256_uk: both values are
--     looked up before the organization is known, so they are unique across all
--     organizations.
--   device_enrollments_device_id_active_uk: at most one ACTIVE enrollment per
--     device, the one commands go to; the backstop if a transition ever skips
--     the device-row lock.
--   *_id_organization_id_uk, device_enrollments_id_device_id_organization_id_uk:
--     id is already unique; these are the targets of composite foreign keys.
--   device_enrollments_inactive_ck: deactivated_at and deactivation_reason are
--     set exactly when the enrollment is INACTIVE.
--   *_organization_id_idx, device_enrollments_device_id_organization_id_idx and
--     the partial *_renews_enrollment_id_idx: the foreign keys and cascades; the
--     device index also serves the lookup of a device's enrollments.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_device_enrollment_status_enum AS ENUM ('PENDING', 'AUTHENTICATED', 'ACTIVE', 'INACTIVE');

CREATE TYPE shrine_device_deactivation_reason_enum AS ENUM (
    'CHECKED_OUT', 'REMOVED', 'ERASED', 'REPLACED', 'RENEWED', 'EXPIRED', 'FORCED', 'VOIDED'
);

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.device_enrollments (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    status shrine_device_enrollment_status_enum NOT NULL DEFAULT 'PENDING',
    identity_certificate_sha256 VARCHAR(64) NOT NULL,
    identity_certificate_not_after TIMESTAMP WITH TIME ZONE NOT NULL,
    attested_serial_number VARCHAR(64) NOT NULL,
    attested_udid VARCHAR(64) NOT NULL,
    push_topic VARCHAR(255) NULL,
    push_token VARCHAR(255) NULL,
    push_magic VARCHAR(64) NULL,
    bootstrap_token_encrypted TEXT NULL,
    awaiting_configuration BOOLEAN NOT NULL DEFAULT FALSE,
    renews_enrollment_id UUID NULL,
    enrolled_at TIMESTAMP WITH TIME ZONE NULL,
    deactivated_at TIMESTAMP WITH TIME ZONE NULL,
    deactivation_reason shrine_device_deactivation_reason_enum NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_enrollments_pk PRIMARY KEY (id),
    CONSTRAINT device_enrollments_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_enrollments_device_id_organization_id_fk FOREIGN KEY (device_id, organization_id)
        REFERENCES shrine.devices (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_enrollments_identity_certificate_sha256_uk UNIQUE (identity_certificate_sha256),
    CONSTRAINT device_enrollments_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT device_enrollments_id_device_id_organization_id_uk UNIQUE (id, device_id, organization_id),
    CONSTRAINT device_enrollments_renews_enrollment_id_fk FOREIGN KEY (renews_enrollment_id, device_id, organization_id)
        REFERENCES shrine.device_enrollments (id, device_id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_enrollments_inactive_ck CHECK (
        (status = 'INACTIVE' AND deactivated_at IS NOT NULL AND deactivation_reason IS NOT NULL)
        OR (status <> 'INACTIVE' AND deactivated_at IS NULL AND deactivation_reason IS NULL)
    )
);

CREATE TABLE shrine.device_enrollment_requests (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    client_identifier_sha256 VARCHAR(64) NOT NULL,
    serial_number VARCHAR(64) NOT NULL,
    renews_enrollment_id UUID NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_enrollment_requests_pk PRIMARY KEY (id),
    CONSTRAINT device_enrollment_requests_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_enrollment_requests_renews_enrollment_id_fk FOREIGN KEY (renews_enrollment_id, organization_id)
        REFERENCES shrine.device_enrollments (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_enrollment_requests_client_identifier_sha256_uk UNIQUE (client_identifier_sha256),
    CONSTRAINT device_enrollment_requests_id_organization_id_uk UNIQUE (id, organization_id)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX device_enrollments_device_id_active_uk
    ON shrine.device_enrollments (device_id)
    WHERE status = 'ACTIVE';

CREATE INDEX device_enrollments_organization_id_idx ON shrine.device_enrollments USING btree (organization_id);

CREATE INDEX device_enrollments_device_id_organization_id_idx
    ON shrine.device_enrollments USING btree (device_id, organization_id);

CREATE INDEX device_enrollments_renews_enrollment_id_idx ON shrine.device_enrollments USING btree (renews_enrollment_id)
    WHERE renews_enrollment_id IS NOT NULL;

CREATE INDEX device_enrollment_requests_organization_id_idx
    ON shrine.device_enrollment_requests USING btree (organization_id);

CREATE INDEX device_enrollment_requests_renews_enrollment_id_idx
    ON shrine.device_enrollment_requests USING btree (renews_enrollment_id)
    WHERE renews_enrollment_id IS NOT NULL;
