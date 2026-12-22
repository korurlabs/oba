-- Oba Database Schema - Kazan: Create Device Posture Snapshots
-- V1_2_261__Kazan_Create_Device_Posture_Snapshots.sql
--
-- A device posture snapshot records one check of one managed Mac against the device rules: the
-- device, its serial number, the check time, per rule the outcome (PASS, FAIL or UNKNOWN) and the
-- value the Mac reported, and the six baseline values the Mac was checked against. Keeping the
-- baseline in the snapshot lets a reviewer see a weakened baseline in the evidence itself, even
-- after the baseline changes again. A snapshot is written once and never updated.
--
-- compliance_evidence.device_posture_snapshot_id makes the snapshot the source of a DEVICE_POSTURE
-- evidence item, and compliance_evidence_type_ck is rebuilt so that DEVICE_POSTURE evidence sets
-- that column and no other source, and every other type leaves it null.
--
-- device_id is a plain id without a foreign key: the device belongs to the shrine device domain,
-- which deletes its own rows, and a snapshot that evidence cites must outlive the Mac it describes.
--
-- Delete rules:
--   compliance_device_posture_snapshots_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its snapshots.
--   compliance_evidence_device_posture_snapshot_id_organization_id_fk ON DELETE NO ACTION: a
--     snapshot that evidence cites cannot be deleted, and the composite key with the organization
--     refuses a snapshot of another organization.
--
-- Indexes:
--   compliance_device_posture_snapshots_id_organization_id_uk: target of the composite foreign key.
--   compliance_device_posture_snapshots_organization_id_idx: the organization foreign key.
--   compliance_evidence_device_posture_snapshot_id_idx: the source foreign key; partial, most
--     evidence leaves it null.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE kazan.compliance_device_posture_snapshots (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- The checked Mac, as the plain id of its shrine device.
    device_id UUID NOT NULL,
    -- The Mac's serial number at the check, the external id of its discovered asset.
    serial_number VARCHAR(64) NOT NULL,
    checked_at TIMESTAMP WITH TIME ZONE NOT NULL,
    -- One object per rule: ruleKey, outcome and observed.
    results JSONB NOT NULL,
    -- The six baseline values the Mac was checked against.
    baseline JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_device_posture_snapshots_pk PRIMARY KEY (id),
    CONSTRAINT compliance_device_posture_snapshots_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT compliance_device_posture_snapshots_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_device_posture_snapshots_serial_number_ck CHECK (btrim(serial_number) <> '')
);

-- =====================================================
-- 2. Alter tables that point at the new one
-- =====================================================

-- DEVICE_POSTURE evidence cites the snapshot of one check; every other type leaves it null.
ALTER TABLE kazan.compliance_evidence
    ADD COLUMN device_posture_snapshot_id UUID NULL,
    ADD CONSTRAINT compliance_evidence_device_posture_snapshot_id_organization_id_fk FOREIGN KEY (device_posture_snapshot_id, organization_id) REFERENCES kazan.compliance_device_posture_snapshots (id, organization_id) ON DELETE NO ACTION,
    DROP CONSTRAINT compliance_evidence_type_ck,
    ADD CONSTRAINT compliance_evidence_type_ck CHECK (
        (type = 'PULL_REQUEST' AND pull_request_id IS NOT NULL AND ticket_id IS NULL AND backup_run_id IS NULL AND device_posture_snapshot_id IS NULL)
        OR (type IN ('TICKET', 'DRILL') AND ticket_id IS NOT NULL AND pull_request_id IS NULL AND backup_run_id IS NULL AND device_posture_snapshot_id IS NULL)
        OR (type = 'BACKUP_RUN' AND backup_run_id IS NOT NULL AND pull_request_id IS NULL AND ticket_id IS NULL AND device_posture_snapshot_id IS NULL)
        OR (type = 'DEVICE_POSTURE' AND device_posture_snapshot_id IS NOT NULL AND pull_request_id IS NULL AND ticket_id IS NULL AND backup_run_id IS NULL)
        OR (type = 'FILE' AND pull_request_id IS NULL AND ticket_id IS NULL AND backup_run_id IS NULL AND device_posture_snapshot_id IS NULL));

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX compliance_device_posture_snapshots_organization_id_idx ON kazan.compliance_device_posture_snapshots USING btree (organization_id);
CREATE INDEX compliance_evidence_device_posture_snapshot_id_idx ON kazan.compliance_evidence USING btree (device_posture_snapshot_id) WHERE device_posture_snapshot_id IS NOT NULL;
