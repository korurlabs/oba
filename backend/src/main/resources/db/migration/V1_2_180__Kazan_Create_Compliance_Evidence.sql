-- Oba Database Schema - Kazan: Create Compliance Evidence
-- V1_2_180__Kazan_Create_Compliance_Evidence.sql
--
-- kazan.compliance_evidence holds the proof that the controls of an organization
-- work, such as a pull request, a ticket, a backup run or uploaded files. Every item
-- has exactly one source, named by its type: the column that matches the type is set
-- and the other source columns are null, which a check enforces. A FILE item has no
-- source column; its files are shrine attachments with entity type EVIDENCE, which
-- V1_2_181 adds. What the evidence shows is in title and description; its context
-- comes from the controls it is linked to. valid_until is set for periodic evidence
-- such as an access review and is never before collected_at.
--
-- Real foreign keys rather than a generic source id, so the database guarantees the
-- source exists. A pull request share and a backup run are referenced together with
-- the organization, so evidence never points to another organization's source. A
-- ticket has no organization column (it belongs to a board), so its foreign key is
-- the only one without organization_id, and the application checks that a ticket
-- belongs to the organization.
--
-- Every item gets a number and a key such as KEVD-07 from the evidence key counter of
-- its organization in kazan.compliance_settings, as controls, assets and risks do.
-- Rows are soft deleted (deleted BOOLEAN, as SoftDeleteBaseEntity maps it), as risks
-- and vulnerabilities are. The counter never goes down, and the unique keys on
-- (organization_id, number) and (organization_id, key) include soft deleted rows on
-- purpose, so a number or a key that was handed out is never handed out again and an
-- old reference to KEVD-07 can never point to different evidence.
--
-- version is the optimistic locking counter. Every write of an evidence item by a
-- client names the version it read, and a write against an older version is refused
-- instead of overwriting a newer change, also a change of the item's control links,
-- since the evidence owns the join table. New items start at 0.
--
-- kazan.compliance_evidence_controls is the join table of the many-to-many from
-- evidence to the controls it proves; the evidence owns it. It holds only the pair.
-- The application checks that evidence and control belong to the same organization.
--
-- Delete rules:
--   compliance_evidence_organization_id_fk ON DELETE CASCADE: deleting an organization
--     deletes its evidence, soft deleted items included.
--   compliance_evidence_pull_request_id_organization_id_fk,
--     compliance_evidence_ticket_id_fk and
--     compliance_evidence_backup_run_id_organization_id_fk ON DELETE NO ACTION: a
--     source that evidence points to cannot be hard deleted, since the type check
--     needs the source of the type and SET NULL would break it and lose the proof.
--     Pull request shares and tickets are soft deleted, so the row and the evidence
--     stay. Backup runs are hard deleted with their backup source, so the
--     application refuses to delete a backup source whose runs are evidence, soft
--     deleted evidence included, since its row still holds the foreign key. NO
--     ACTION rather than RESTRICT, so an organization delete, which cascades to
--     both, is checked only at the end of the statement.
--   compliance_evidence_controls_evidence_id_fk and
--     compliance_evidence_controls_control_id_fk ON DELETE CASCADE: deleting the row
--     of a control or of evidence deletes its links. Evidence is soft deleted, so
--     only an organization delete removes it: the control links of soft deleted
--     evidence stay in the join table and are not read. Deleting a control removes
--     its links to soft deleted evidence too.
--   compliance_evidence_collected_by_id_fk, compliance_evidence_created_by_id_fk and
--     compliance_evidence_updated_by_id_fk ON DELETE SET NULL: the rows outlive the users
--     who wrote them.
--
-- Indexes:
--   compliance_evidence_organization_id_number_uk and
--     compliance_evidence_organization_id_key_uk enforce the unique number and key per
--     organization, soft deleted rows included; the key one also serves the key filter
--     and the organization_id foreign key.
--   pull_request_shares_id_organization_id_uk and backup_runs_id_organization_id_uk
--     targets of the composite source foreign keys.
--   compliance_evidence_pull_request_id_idx, compliance_evidence_ticket_id_idx and
--     compliance_evidence_backup_run_id_idx the source foreign keys, and the evidence of
--     a source; partial, since most rows leave each column null.
--   compliance_evidence_controls_pk leads with evidence_id and serves that foreign key.
--   compliance_evidence_controls_control_id_idx the control foreign key and the
--     evidence of a control.
--   compliance_evidence_collected_by_id_idx, compliance_evidence_created_by_id_idx and
--     compliance_evidence_updated_by_id_idx serve the user foreign keys (SET NULL on
--     user delete).

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_compliance_evidence_type_enum AS ENUM ('PULL_REQUEST', 'TICKET', 'BACKUP_RUN', 'FILE');

-- =====================================================
-- 2. Alter tables
-- =====================================================

-- evidence_key_counter is the last evidence number handed out; the application
-- increments it under the settings row lock when it creates evidence.
ALTER TABLE kazan.compliance_settings
    ADD COLUMN evidence_key_prefix VARCHAR(10) NOT NULL DEFAULT 'KEVD',
    ADD COLUMN evidence_key_counter INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT compliance_settings_evidence_key_prefix_ck CHECK (evidence_key_prefix ~ '^[A-Z][A-Z0-9]{1,9}$'),
    ADD CONSTRAINT compliance_settings_evidence_key_counter_ck CHECK (evidence_key_counter >= 0);

-- Lets evidence reference a pull request share together with its organization, so the foreign key itself
-- keeps evidence from pointing at a share of another organization.
ALTER TABLE kazan.pull_request_shares
    ADD CONSTRAINT pull_request_shares_id_organization_id_uk UNIQUE (id, organization_id);

-- The same for backup runs: the composite key the evidence foreign key references.
ALTER TABLE kazan.backup_runs
    ADD CONSTRAINT backup_runs_id_organization_id_uk UNIQUE (id, organization_id);

-- =====================================================
-- 3. Create tables
-- =====================================================

-- The evidence register: one row per proof that a control works, pointing at its source or holding files.
CREATE TABLE kazan.compliance_evidence (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- Sequence number per organization from evidence_key_counter; never reused, soft deleted rows included.
    number INTEGER NOT NULL,
    -- Readable key such as KEVD-12: the prefix in force at creation plus the number.
    key VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    description VARCHAR(20000) NULL,
    type kazan_compliance_evidence_type_enum NOT NULL,
    -- The source of the evidence: exactly the column of its type is set, none for FILE, whose files live in
    -- shrine.attachments.
    pull_request_id UUID NULL,
    ticket_id UUID NULL,
    backup_run_id UUID NULL,
    -- The day the proof was gathered, and the member who gathered it.
    collected_at DATE NOT NULL,
    collected_by_id UUID NULL,
    -- Last day the proof counts; null when it does not expire.
    valid_until DATE NULL,
    -- Optimistic locking counter, bumped by writes of the evidence and of its control links.
    version BIGINT NOT NULL DEFAULT 0,
    created_by_id UUID NULL,
    updated_by_id UUID NULL,
    -- Soft delete flag, so a key once handed out keeps pointing to the same evidence.
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_evidence_pk PRIMARY KEY (id),
    CONSTRAINT compliance_evidence_organization_id_number_uk UNIQUE (organization_id, number),
    CONSTRAINT compliance_evidence_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT compliance_evidence_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    -- The composite foreign keys tie a pull request share or backup run to the evidence's own organization.
    CONSTRAINT compliance_evidence_pull_request_id_organization_id_fk FOREIGN KEY (pull_request_id, organization_id) REFERENCES kazan.pull_request_shares (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT compliance_evidence_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kazan.tickets (id) ON DELETE NO ACTION,
    CONSTRAINT compliance_evidence_backup_run_id_organization_id_fk FOREIGN KEY (backup_run_id, organization_id) REFERENCES kazan.backup_runs (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT compliance_evidence_collected_by_id_fk FOREIGN KEY (collected_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_evidence_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_evidence_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_evidence_number_ck CHECK (number >= 1),
    CONSTRAINT compliance_evidence_title_ck CHECK (btrim(title) <> ''),
    -- Evidence cannot expire before it was collected.
    CONSTRAINT compliance_evidence_valid_until_ck CHECK (valid_until IS NULL OR valid_until >= collected_at),
    -- Each type points at exactly its own source, so an auditor can follow it; a file points at none.
    CONSTRAINT compliance_evidence_type_ck CHECK (
        (type = 'PULL_REQUEST' AND pull_request_id IS NOT NULL AND ticket_id IS NULL AND backup_run_id IS NULL)
        OR (type = 'TICKET' AND ticket_id IS NOT NULL AND pull_request_id IS NULL AND backup_run_id IS NULL)
        OR (type = 'BACKUP_RUN' AND backup_run_id IS NOT NULL AND pull_request_id IS NULL AND ticket_id IS NULL)
        OR (type = 'FILE' AND pull_request_id IS NULL AND ticket_id IS NULL AND backup_run_id IS NULL))
);

-- Join table of evidence and the controls it proves; the evidence owns it.
CREATE TABLE kazan.compliance_evidence_controls (
    evidence_id UUID NOT NULL,
    control_id UUID NOT NULL,
    CONSTRAINT compliance_evidence_controls_pk PRIMARY KEY (evidence_id, control_id),
    CONSTRAINT compliance_evidence_controls_evidence_id_fk FOREIGN KEY (evidence_id) REFERENCES kazan.compliance_evidence (id) ON DELETE CASCADE,
    CONSTRAINT compliance_evidence_controls_control_id_fk FOREIGN KEY (control_id) REFERENCES kazan.compliance_controls (id) ON DELETE CASCADE
);

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX compliance_evidence_pull_request_id_idx ON kazan.compliance_evidence USING btree (pull_request_id) WHERE pull_request_id IS NOT NULL;
CREATE INDEX compliance_evidence_ticket_id_idx ON kazan.compliance_evidence USING btree (ticket_id) WHERE ticket_id IS NOT NULL;
CREATE INDEX compliance_evidence_backup_run_id_idx ON kazan.compliance_evidence USING btree (backup_run_id) WHERE backup_run_id IS NOT NULL;
CREATE INDEX compliance_evidence_collected_by_id_idx ON kazan.compliance_evidence USING btree (collected_by_id);
CREATE INDEX compliance_evidence_created_by_id_idx ON kazan.compliance_evidence USING btree (created_by_id);
CREATE INDEX compliance_evidence_updated_by_id_idx ON kazan.compliance_evidence USING btree (updated_by_id);
CREATE INDEX compliance_evidence_controls_control_id_idx ON kazan.compliance_evidence_controls USING btree (control_id);
