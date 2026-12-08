-- Oba Database Schema - Kazan: Create Compliance Playbooks And Drills
-- V1_2_177__Kazan_Create_Compliance_Playbooks_And_Drills.sql
--
-- A playbook is a reusable list of steps an agent performs. A drill ties a playbook
-- to a risk, an objective list (each optionally proving a control), a board, an
-- assignee (an agent user that executes it) and a reviewer (a person). Each run of a
-- drill is a Kazan ticket of type DRILL on the drill's board (tickets.drill_id), so the
-- ticket and agent flow runs it. Steps and objectives are JSONB lists in list order,
-- so there is no position column.
--
-- Playbooks and drills get a number and a key (KPBK-07, KDRL-03) from counters in
-- kazan.compliance_settings, as risks and evidence do, and are soft deleted
-- (deleted BOOLEAN) so a handed out key never points elsewhere.
--
-- Also here: tickets.drill_id (the drill a DRILL ticket runs) and
-- vulnerabilities.playbook_id (the playbook that responds to a vulnerability).
--
-- Delete rules:
--   *_organization_id_fk ON DELETE CASCADE: deleting an organization deletes its
--     playbooks and drills.
--   compliance_drills_risk_id_organization_id_fk,
--     compliance_drills_playbook_id_organization_id_fk,
--     compliance_drills_board_id_organization_id_fk NO ACTION: a risk, playbook or
--     board a drill uses cannot be hard deleted; risks and playbooks are soft deleted,
--     so the row stays and the application refuses to delete one that a live drill
--     uses. NO ACTION rather than RESTRICT so an organization delete, which cascades
--     to all of them, is checked at the end of the statement.
--   compliance_drills_assignee_id_fk, compliance_drills_reviewer_id_fk NO ACTION: a
--     user who is assignee or reviewer of a drill cannot be hard deleted; users are
--     retired, not deleted.
--   the created_by and updated_by foreign keys ON DELETE SET NULL: rows outlive the
--     users who wrote them.
--   tickets_drill_id_fk NO ACTION: a drill with tickets is never hard deleted (drills
--     are soft deleted), so its run history stays.
--   vulnerabilities_playbook_id_organization_id_fk NO ACTION: a referenced playbook
--     cannot be hard deleted.
--
-- Indexes:
--   *_organization_id_number_uk and *_organization_id_key_uk: unique number and key
--     per organization, soft deleted rows included; they also serve the organization_id
--     foreign key and the by-key lookup.
--   compliance_playbooks_id_organization_id_uk, compliance_drills_id_organization_id_uk
--     and compliance_risks_id_organization_id_uk: targets of the composite foreign keys
--     that keep a reference inside one organization.
--   compliance_drills_risk_id_idx, _playbook_id_idx, _board_id_idx, _assignee_id_idx,
--     _reviewer_id_idx and the created_by and updated_by indexes: the foreign keys (SET
--     NULL or NO ACTION checks scan the child) and the drills of a risk or playbook.
--   tickets_drill_id_open_uk: one open ticket per drill, the backstop of two Starts
--     racing; also serves the tickets_drill_id_fk check for open tickets.
--   tickets_drill_id_idx: the run history of a drill and the foreign key; partial, most
--     tickets leave drill_id null.
--   vulnerabilities_playbook_id_idx: the foreign key and the usage of a playbook;
--     partial, most rows leave it null.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_compliance_drill_type_enum AS ENUM ('CHAOS_ENGINEERING', 'BACKUP_RESTORE', 'DISASTER_RECOVERY', 'SECURITY_INCIDENT');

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
    -- The board that holds the ticket of each run.
    board_id UUID NOT NULL,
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
    -- The composite foreign keys tie the risk, the playbook and the board to the drill's own organization.
    CONSTRAINT compliance_drills_risk_id_organization_id_fk FOREIGN KEY (risk_id, organization_id) REFERENCES kazan.compliance_risks (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT compliance_drills_playbook_id_organization_id_fk FOREIGN KEY (playbook_id, organization_id) REFERENCES kazan.compliance_playbooks (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT compliance_drills_board_id_organization_id_fk FOREIGN KEY (board_id, organization_id) REFERENCES kazan.boards (id, organization_id) ON DELETE NO ACTION,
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

-- =====================================================
-- 4. Alter tables that point at the new ones
-- =====================================================

-- The playbook that responds to a vulnerability.
ALTER TABLE kazan.vulnerabilities
    ADD COLUMN playbook_id UUID NULL,
    ADD CONSTRAINT vulnerabilities_playbook_id_organization_id_fk FOREIGN KEY (playbook_id, organization_id) REFERENCES kazan.compliance_playbooks (id, organization_id) ON DELETE NO ACTION;

-- The drill a DRILL ticket runs. Set only when a drill is started.
ALTER TABLE kazan.tickets
    ADD COLUMN drill_id UUID NULL,
    ADD CONSTRAINT tickets_drill_id_fk FOREIGN KEY (drill_id) REFERENCES kazan.compliance_drills (id) ON DELETE NO ACTION,
    ADD CONSTRAINT tickets_drill_id_ck CHECK ((type = 'DRILL') = (drill_id IS NOT NULL));

-- =====================================================
-- 5. Create indexes
-- =====================================================

CREATE INDEX compliance_playbooks_created_by_id_idx ON kazan.compliance_playbooks USING btree (created_by_id);
CREATE INDEX compliance_playbooks_updated_by_id_idx ON kazan.compliance_playbooks USING btree (updated_by_id);

CREATE INDEX compliance_drills_risk_id_idx ON kazan.compliance_drills USING btree (risk_id);
CREATE INDEX compliance_drills_board_id_idx ON kazan.compliance_drills USING btree (board_id);
CREATE INDEX compliance_drills_playbook_id_idx ON kazan.compliance_drills USING btree (playbook_id);
CREATE INDEX compliance_drills_assignee_id_idx ON kazan.compliance_drills USING btree (assignee_id);
CREATE INDEX compliance_drills_reviewer_id_idx ON kazan.compliance_drills USING btree (reviewer_id);
CREATE INDEX compliance_drills_created_by_id_idx ON kazan.compliance_drills USING btree (created_by_id);
CREATE INDEX compliance_drills_updated_by_id_idx ON kazan.compliance_drills USING btree (updated_by_id);

CREATE UNIQUE INDEX tickets_drill_id_open_uk ON kazan.tickets USING btree (drill_id) WHERE drill_id IS NOT NULL AND deleted = FALSE AND status <> 'DONE';
CREATE INDEX tickets_drill_id_idx ON kazan.tickets USING btree (drill_id) WHERE drill_id IS NOT NULL;
CREATE INDEX vulnerabilities_playbook_id_idx ON kazan.vulnerabilities USING btree (playbook_id) WHERE playbook_id IS NOT NULL;
