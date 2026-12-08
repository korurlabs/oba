-- Oba Database Schema - Kazan: Create Compliance Playbooks And Drills
-- V1_2_177__Kazan_Create_Compliance_Playbooks_And_Drills.sql
--
-- A playbook is a reusable list of steps an agent performs. A drill ties a playbook
-- to a risk, an objective list (each optionally proving a control), an assignee (an
-- agent user that executes it) and a reviewer (a person). A drill run is one
-- execution of a drill by one Kaya agent run; it holds a snapshot of the playbook
-- steps and of the objectives, so a finished run never changes when the playbook or
-- the drill is edited. Steps, objectives and results are JSONB lists in list order,
-- so there is no position column. Step status lives in the JSONB only (a Java enum).
--
-- Playbooks and drills get a number and a key (KPBK-07, KDRL-03) from counters in
-- kazan.compliance_settings, as risks and evidence do, and are soft deleted
-- (deleted BOOLEAN) so a handed out key never points elsewhere. Drill runs are never
-- deleted in v1 and have no key. A run is final when its status is COMPLETED, FAILED
-- or CANCELLED and then ended_at is set.
--
-- Also here: agent_runs.drill_run_id (the drill run an agent run of kind DRILL
-- executes), vulnerabilities.playbook_id (the playbook that responds to a
-- vulnerability) and compliance_evidence.drill_run_id with the DRILL_RUN type.
--
-- Delete rules:
--   *_organization_id_fk ON DELETE CASCADE: deleting an organization deletes its
--     playbooks, drills and runs.
--   compliance_drills_risk_id_organization_id_fk,
--     compliance_drills_playbook_id_organization_id_fk NO ACTION: a risk or playbook
--     a drill uses cannot be hard deleted; both are soft deleted, so the row stays and
--     the application refuses to delete one that a live drill uses. NO ACTION rather
--     than RESTRICT so an organization delete, which cascades to both, is checked at
--     the end of the statement.
--   compliance_drills_assignee_id_fk, compliance_drills_reviewer_id_fk NO ACTION: a
--     user who is assignee or reviewer of a drill cannot be hard deleted; users are
--     retired, not deleted.
--   compliance_drill_runs_drill_id_organization_id_fk NO ACTION: a drill with runs is
--     never hard deleted, so its history stays.
--   compliance_drill_runs_assignee_id_fk, _reviewer_id_fk, _created_by_id_fk and
--     the updated_by foreign keys of the other tables ON DELETE SET NULL: rows
--     outlive the users who wrote them.
--   agent_runs_drill_run_id_fk ON DELETE SET NULL: an agent run outlives its drill
--     run, as it outlives its ticket.
--   vulnerabilities_playbook_id_organization_id_fk and
--     compliance_evidence_drill_run_id_organization_id_fk NO ACTION: a playbook or
--     run that is referenced cannot be hard deleted; SET NULL would break the
--     evidence type check and lose the proof.
--
-- Indexes:
--   *_organization_id_number_uk and *_organization_id_key_uk: unique number and key
--     per organization, soft deleted rows included; they also serve the organization_id
--     foreign key and the by-key lookup.
--   compliance_playbooks_id_organization_id_uk, compliance_drills_id_organization_id_uk,
--     compliance_risks_id_organization_id_uk and compliance_drill_runs_id_organization_id_uk:
--     targets of the composite foreign keys that keep a reference inside one organization.
--   compliance_drills_risk_id_idx, _playbook_id_idx, _assignee_id_idx, _reviewer_id_idx
--     and the created_by and updated_by indexes: the foreign keys (SET NULL or NO ACTION
--     checks scan the child) and the drills of a risk or playbook.
--   compliance_drill_runs_drill_id_started_at_idx: the run history of a drill, newest first.
--   compliance_drill_runs_drill_id_running_uk: one RUNNING run per drill, which is the
--     lock that makes a second Start fail.
--   compliance_drill_runs_organization_id_idx, _assignee_id_idx, _reviewer_id_idx, _created_by_id_idx: the
--     user foreign keys (SET NULL).
--   agent_runs_drill_run_id_uk: one agent run per drill run; also serves the foreign key.
--   vulnerabilities_playbook_id_idx and compliance_evidence_drill_run_id_idx: the
--     foreign keys and the usage of a playbook or run; partial, most rows leave them null.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_compliance_drill_type_enum AS ENUM ('CHAOS_ENGINEERING', 'BACKUP_RESTORE', 'DISASTER_RECOVERY', 'SECURITY_INCIDENT');
CREATE TYPE kazan_compliance_drill_run_status_enum AS ENUM ('RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED');

-- =====================================================
-- 2. Alter tables
-- =====================================================

-- The counters are the last number handed out; the application increments them under the settings row lock.
ALTER TABLE kazan.compliance_settings
    ADD COLUMN playbook_key_prefix VARCHAR(10) NOT NULL DEFAULT 'KPBK',
    ADD COLUMN playbook_key_counter INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN drill_key_prefix VARCHAR(10) NOT NULL DEFAULT 'KDRL',
    ADD COLUMN drill_key_counter INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT compliance_settings_playbook_key_prefix_ck CHECK (playbook_key_prefix ~ '^[A-Z][A-Z0-9]{1,9}$'),
    ADD CONSTRAINT compliance_settings_playbook_key_counter_ck CHECK (playbook_key_counter >= 0),
    ADD CONSTRAINT compliance_settings_drill_key_prefix_ck CHECK (drill_key_prefix ~ '^[A-Z][A-Z0-9]{1,9}$'),
    ADD CONSTRAINT compliance_settings_drill_key_counter_ck CHECK (drill_key_counter >= 0);

-- Lets a drill reference a risk together with its organization.
ALTER TABLE kazan.compliance_risks
    ADD CONSTRAINT compliance_risks_id_organization_id_uk UNIQUE (id, organization_id);

-- =====================================================
-- 3. Create tables
-- =====================================================

-- A reusable list of steps an agent performs.
CREATE TABLE kazan.compliance_playbooks (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- Sequence number per organization from playbook_key_counter; never reused, soft deleted rows included.
    number INTEGER NOT NULL,
    -- Readable key such as KPBK-07: the prefix in force at creation plus the number.
    key VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    description VARCHAR(20000) NULL,
    -- Ordered list of {title, instructions, command, expectedOutcome}; at least one step, at most 50 (application).
    steps JSONB NOT NULL,
    -- Optimistic locking counter.
    version BIGINT NOT NULL DEFAULT 0,
    created_by_id UUID NULL,
    updated_by_id UUID NULL,
    -- Soft delete flag, so a key once handed out keeps pointing to the same playbook.
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_playbooks_pk PRIMARY KEY (id),
    CONSTRAINT compliance_playbooks_organization_id_number_uk UNIQUE (organization_id, number),
    CONSTRAINT compliance_playbooks_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT compliance_playbooks_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT compliance_playbooks_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_playbooks_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_playbooks_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_playbooks_number_ck CHECK (number >= 1),
    CONSTRAINT compliance_playbooks_title_ck CHECK (btrim(title) <> ''),
    -- A playbook without steps has nothing to run.
    CONSTRAINT compliance_playbooks_steps_ck CHECK (jsonb_typeof(steps) = 'array' AND jsonb_array_length(steps) >= 1)
);

-- A scheduled rehearsal of a playbook against a risk.
CREATE TABLE kazan.compliance_drills (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- Sequence number per organization from drill_key_counter; never reused, soft deleted rows included.
    number INTEGER NOT NULL,
    -- Readable key such as KDRL-03: the prefix in force at creation plus the number.
    key VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    type kazan_compliance_drill_type_enum NOT NULL,
    scenario VARCHAR(20000) NOT NULL,
    risk_id UUID NOT NULL,
    playbook_id UUID NOT NULL,
    -- List of {description, controlId}; at least one, at most 20 (application).
    objectives JSONB NOT NULL,
    -- The agent user that executes a run, and the person who follows it.
    assignee_id UUID NOT NULL,
    reviewer_id UUID NOT NULL,
    -- Months between drills; with next_due_on it drives the overdue state. Both null for a one-off drill.
    interval_months INTEGER NULL,
    next_due_on DATE NULL,
    -- Optimistic locking counter.
    version BIGINT NOT NULL DEFAULT 0,
    created_by_id UUID NULL,
    updated_by_id UUID NULL,
    -- Soft delete flag, so a key once handed out keeps pointing to the same drill.
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_drills_pk PRIMARY KEY (id),
    CONSTRAINT compliance_drills_organization_id_number_uk UNIQUE (organization_id, number),
    CONSTRAINT compliance_drills_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT compliance_drills_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT compliance_drills_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    -- The composite foreign keys tie the risk and the playbook to the drill's own organization.
    CONSTRAINT compliance_drills_risk_id_organization_id_fk FOREIGN KEY (risk_id, organization_id) REFERENCES kazan.compliance_risks (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT compliance_drills_playbook_id_organization_id_fk FOREIGN KEY (playbook_id, organization_id) REFERENCES kazan.compliance_playbooks (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT compliance_drills_assignee_id_fk FOREIGN KEY (assignee_id) REFERENCES shrine.users (id) ON DELETE NO ACTION,
    CONSTRAINT compliance_drills_reviewer_id_fk FOREIGN KEY (reviewer_id) REFERENCES shrine.users (id) ON DELETE NO ACTION,
    CONSTRAINT compliance_drills_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_drills_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_drills_number_ck CHECK (number >= 1),
    CONSTRAINT compliance_drills_title_ck CHECK (btrim(title) <> ''),
    CONSTRAINT compliance_drills_scenario_ck CHECK (btrim(scenario) <> ''),
    CONSTRAINT compliance_drills_objectives_ck CHECK (jsonb_typeof(objectives) = 'array' AND jsonb_array_length(objectives) >= 1),
    CONSTRAINT compliance_drills_interval_months_ck CHECK (interval_months IS NULL OR interval_months BETWEEN 1 AND 36)
);

-- One execution of a drill by one agent run. Never deleted in v1.
CREATE TABLE kazan.compliance_drill_runs (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    drill_id UUID NOT NULL,
    -- Copied from the drill on Start and never changed; null once the user is deleted.
    assignee_id UUID NULL,
    reviewer_id UUID NULL,
    status kazan_compliance_drill_run_status_enum NOT NULL,
    -- Snapshot of the playbook steps with status, output and timestamps per step.
    steps JSONB NOT NULL,
    -- Snapshot of the objectives with the grade (met, note) the agent writes on completion.
    results JSONB NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    -- Set when the run reaches a final status.
    ended_at TIMESTAMP WITH TIME ZONE NULL,
    -- Code plus detail, set on FAILED and CANCELLED.
    failure_reason VARCHAR(1000) NULL,
    lessons_learned VARCHAR(20000) NULL,
    -- Optimistic locking counter.
    version BIGINT NOT NULL DEFAULT 0,
    -- Who pressed Start.
    created_by_id UUID NULL,
    updated_by_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_drill_runs_pk PRIMARY KEY (id),
    CONSTRAINT compliance_drill_runs_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT compliance_drill_runs_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_drill_runs_drill_id_organization_id_fk FOREIGN KEY (drill_id, organization_id) REFERENCES kazan.compliance_drills (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT compliance_drill_runs_assignee_id_fk FOREIGN KEY (assignee_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_drill_runs_reviewer_id_fk FOREIGN KEY (reviewer_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_drill_runs_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_drill_runs_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_drill_runs_steps_ck CHECK (jsonb_typeof(steps) = 'array'),
    CONSTRAINT compliance_drill_runs_results_ck CHECK (jsonb_typeof(results) = 'array'),
    -- A run cannot end before it started.
    CONSTRAINT compliance_drill_runs_ended_at_ck CHECK (ended_at IS NULL OR ended_at >= started_at),
    -- A RUNNING run has not ended; every final run has.
    CONSTRAINT compliance_drill_runs_status_ended_at_ck CHECK ((status = 'RUNNING') = (ended_at IS NULL))
);

-- =====================================================
-- 4. Alter tables that point at the new ones
-- =====================================================

-- The drill run an agent run of kind DRILL executes.
ALTER TABLE kaya.agent_runs
    ADD COLUMN drill_run_id UUID NULL,
    ADD CONSTRAINT agent_runs_drill_run_id_fk FOREIGN KEY (drill_run_id) REFERENCES kazan.compliance_drill_runs (id) ON DELETE SET NULL,
    -- A DRILL run that is still live always has its drill run; a finished one may lose it (SET NULL).
    ADD CONSTRAINT agent_runs_drill_run_id_ck CHECK (kind <> 'DRILL' OR drill_run_id IS NOT NULL OR state NOT IN ('QUEUED', 'RUNNING'));

-- The playbook that responds to a vulnerability.
ALTER TABLE kazan.vulnerabilities
    ADD COLUMN playbook_id UUID NULL,
    ADD CONSTRAINT vulnerabilities_playbook_id_organization_id_fk FOREIGN KEY (playbook_id, organization_id) REFERENCES kazan.compliance_playbooks (id, organization_id) ON DELETE NO ACTION;

-- Evidence of type DRILL_RUN points at a completed drill run.
ALTER TABLE kazan.compliance_evidence
    ADD COLUMN drill_run_id UUID NULL,
    ADD CONSTRAINT compliance_evidence_drill_run_id_organization_id_fk FOREIGN KEY (drill_run_id, organization_id) REFERENCES kazan.compliance_drill_runs (id, organization_id) ON DELETE NO ACTION,
    DROP CONSTRAINT compliance_evidence_type_ck,
    ADD CONSTRAINT compliance_evidence_type_ck CHECK (
        (type = 'PULL_REQUEST' AND pull_request_id IS NOT NULL AND ticket_id IS NULL AND backup_run_id IS NULL AND drill_run_id IS NULL)
        OR (type = 'TICKET' AND ticket_id IS NOT NULL AND pull_request_id IS NULL AND backup_run_id IS NULL AND drill_run_id IS NULL)
        OR (type = 'BACKUP_RUN' AND backup_run_id IS NOT NULL AND pull_request_id IS NULL AND ticket_id IS NULL AND drill_run_id IS NULL)
        OR (type = 'DRILL_RUN' AND drill_run_id IS NOT NULL AND pull_request_id IS NULL AND ticket_id IS NULL AND backup_run_id IS NULL)
        OR (type = 'FILE' AND pull_request_id IS NULL AND ticket_id IS NULL AND backup_run_id IS NULL AND drill_run_id IS NULL));

-- =====================================================
-- 5. Create indexes
-- =====================================================

CREATE INDEX compliance_playbooks_created_by_id_idx ON kazan.compliance_playbooks USING btree (created_by_id);
CREATE INDEX compliance_playbooks_updated_by_id_idx ON kazan.compliance_playbooks USING btree (updated_by_id);

CREATE INDEX compliance_drills_risk_id_idx ON kazan.compliance_drills USING btree (risk_id);
CREATE INDEX compliance_drills_playbook_id_idx ON kazan.compliance_drills USING btree (playbook_id);
CREATE INDEX compliance_drills_assignee_id_idx ON kazan.compliance_drills USING btree (assignee_id);
CREATE INDEX compliance_drills_reviewer_id_idx ON kazan.compliance_drills USING btree (reviewer_id);
CREATE INDEX compliance_drills_created_by_id_idx ON kazan.compliance_drills USING btree (created_by_id);
CREATE INDEX compliance_drills_updated_by_id_idx ON kazan.compliance_drills USING btree (updated_by_id);

CREATE INDEX compliance_drill_runs_drill_id_started_at_idx ON kazan.compliance_drill_runs USING btree (drill_id, started_at DESC);
CREATE UNIQUE INDEX compliance_drill_runs_drill_id_running_uk ON kazan.compliance_drill_runs USING btree (drill_id) WHERE status = 'RUNNING';
CREATE INDEX compliance_drill_runs_organization_id_idx ON kazan.compliance_drill_runs USING btree (organization_id);
CREATE INDEX compliance_drill_runs_assignee_id_idx ON kazan.compliance_drill_runs USING btree (assignee_id);
CREATE INDEX compliance_drill_runs_reviewer_id_idx ON kazan.compliance_drill_runs USING btree (reviewer_id);
CREATE INDEX compliance_drill_runs_created_by_id_idx ON kazan.compliance_drill_runs USING btree (created_by_id);
CREATE INDEX compliance_drill_runs_updated_by_id_idx ON kazan.compliance_drill_runs USING btree (updated_by_id);

CREATE UNIQUE INDEX agent_runs_drill_run_id_uk ON kaya.agent_runs USING btree (drill_run_id) WHERE drill_run_id IS NOT NULL;
CREATE INDEX vulnerabilities_playbook_id_idx ON kazan.vulnerabilities USING btree (playbook_id) WHERE playbook_id IS NOT NULL;
CREATE INDEX compliance_evidence_drill_run_id_idx ON kazan.compliance_evidence USING btree (drill_run_id) WHERE drill_run_id IS NOT NULL;
