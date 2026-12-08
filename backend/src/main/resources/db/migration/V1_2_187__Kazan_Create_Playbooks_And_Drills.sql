-- Oba Database Schema - Kazan: Create Playbooks And Drills
-- V1_2_187__Kazan_Create_Playbooks_And_Drills.sql
--
-- A playbook is a reusable list of steps an agent performs. A drill ties a playbook
-- to a risk, an objective list (each optionally proving a control), a board, an
-- assignee (an agent user that executes it) and a reviewer (a person). Each run of a
-- drill is a Kazan ticket of type DRILL on the drill's board (tickets.drill_id), so the
-- ticket and agent flow runs it. Steps and objectives are JSONB lists in list order,
-- so there is no position column.
--
-- A playbook gets a number and a key (KPBK-07) from the PLAYBOOK kind of
-- shrine.key_sequences. A drill has no key: it is named by its title and addressed by
-- id, and each run is a ticket that carries the board's ticket key. Both are soft
-- deleted (deleted BOOLEAN): a playbook key once handed out never points elsewhere, and
-- the run tickets of a drill keep their drill.
--
-- Also here: tickets.drill_id (the drill a DRILL ticket runs) and
-- vulnerabilities.playbook_id (the playbook that responds to a vulnerability).
--
-- Delete rules:
--   *_organization_id_fk ON DELETE CASCADE: deleting an organization deletes its
--     playbooks and drills.
--   drills_risk_id_organization_id_fk,
--     drills_playbook_id_organization_id_fk,
--     drills_board_id_organization_id_fk NO ACTION: a risk, playbook or
--     board a drill uses cannot be hard deleted; risks and playbooks are soft deleted,
--     so the row stays and the application refuses to delete one that a live drill
--     uses. NO ACTION rather than RESTRICT so an organization delete, which cascades
--     to all of them, is checked at the end of the statement.
--   drills_assignee_id_fk, drills_reviewer_id_fk NO ACTION: a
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
--   playbooks_organization_id_number_uk and playbooks_organization_id_key_uk: unique
--     number and key per organization, soft deleted rows included; they also serve the
--     organization_id foreign key and the by-key lookup. Drills have no key, so
--     drills_organization_id_idx serves their organization foreign key.
--   playbooks_id_organization_id_uk, drills_id_organization_id_uk
--     and compliance_risks_id_organization_id_uk: targets of the composite foreign keys
--     that keep a reference inside one organization.
--   drills_risk_id_idx, _playbook_id_idx, _board_id_idx, _assignee_id_idx,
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

CREATE TYPE kazan_drill_type_enum AS ENUM ('CHAOS_ENGINEERING', 'BACKUP_RESTORE', 'DISASTER_RECOVERY', 'SECURITY_INCIDENT');

-- =====================================================
-- 2. Alter tables
-- =====================================================

-- Lets a drill reference a risk together with its organization.
ALTER TABLE kazan.compliance_risks
    ADD CONSTRAINT compliance_risks_id_organization_id_uk UNIQUE (id, organization_id);

-- =====================================================
-- 3. Create tables
-- =====================================================

-- A reusable list of steps an agent performs.
CREATE TABLE kazan.playbooks (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- Sequence number per organization from the PLAYBOOK key sequence (shrine.key_sequences); never reused, soft deleted rows included.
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
    CONSTRAINT playbooks_pk PRIMARY KEY (id),
    CONSTRAINT playbooks_organization_id_number_uk UNIQUE (organization_id, number),
    CONSTRAINT playbooks_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT playbooks_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT playbooks_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT playbooks_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT playbooks_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT playbooks_number_ck CHECK (number >= 1),
    CONSTRAINT playbooks_title_ck CHECK (btrim(title) <> ''),
    -- A playbook without steps has nothing to run.
    CONSTRAINT playbooks_steps_ck CHECK (jsonb_typeof(steps) = 'array' AND jsonb_array_length(steps) >= 1)
);

-- A scheduled rehearsal of a playbook against a risk.
CREATE TABLE kazan.drills (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    title VARCHAR(255) NOT NULL,
    type kazan_drill_type_enum NOT NULL,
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
    -- Soft delete flag, so the run tickets of a drill keep their drill.
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT drills_pk PRIMARY KEY (id),
    CONSTRAINT drills_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT drills_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    -- The composite foreign keys tie the risk, the playbook and the board to the drill's own organization.
    CONSTRAINT drills_risk_id_organization_id_fk FOREIGN KEY (risk_id, organization_id) REFERENCES kazan.compliance_risks (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT drills_playbook_id_organization_id_fk FOREIGN KEY (playbook_id, organization_id) REFERENCES kazan.playbooks (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT drills_board_id_organization_id_fk FOREIGN KEY (board_id, organization_id) REFERENCES kazan.boards (id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT drills_assignee_id_fk FOREIGN KEY (assignee_id) REFERENCES shrine.users (id) ON DELETE NO ACTION,
    CONSTRAINT drills_reviewer_id_fk FOREIGN KEY (reviewer_id) REFERENCES shrine.users (id) ON DELETE NO ACTION,
    CONSTRAINT drills_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT drills_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT drills_title_ck CHECK (btrim(title) <> ''),
    CONSTRAINT drills_scenario_ck CHECK (btrim(scenario) <> ''),
    CONSTRAINT drills_objectives_ck CHECK (jsonb_typeof(objectives) = 'array' AND jsonb_array_length(objectives) >= 1),
    CONSTRAINT drills_interval_months_ck CHECK (interval_months IS NULL OR interval_months BETWEEN 1 AND 36)
);

-- =====================================================
-- 4. Alter tables that point at the new ones
-- =====================================================

-- The playbook that responds to a vulnerability.
ALTER TABLE kazan.vulnerabilities
    ADD COLUMN playbook_id UUID NULL,
    ADD CONSTRAINT vulnerabilities_playbook_id_organization_id_fk FOREIGN KEY (playbook_id, organization_id) REFERENCES kazan.playbooks (id, organization_id) ON DELETE NO ACTION;

-- The drill a DRILL ticket runs. Set only when a drill is started.
ALTER TABLE kazan.tickets
    ADD COLUMN drill_id UUID NULL,
    ADD CONSTRAINT tickets_drill_id_fk FOREIGN KEY (drill_id) REFERENCES kazan.drills (id) ON DELETE NO ACTION,
    ADD CONSTRAINT tickets_drill_id_ck CHECK ((type = 'DRILL') = (drill_id IS NOT NULL));

-- =====================================================
-- 5. Create indexes
-- =====================================================

CREATE INDEX playbooks_created_by_id_idx ON kazan.playbooks USING btree (created_by_id);
CREATE INDEX playbooks_updated_by_id_idx ON kazan.playbooks USING btree (updated_by_id);

CREATE INDEX drills_organization_id_idx ON kazan.drills USING btree (organization_id);
CREATE INDEX drills_risk_id_idx ON kazan.drills USING btree (risk_id);
CREATE INDEX drills_board_id_idx ON kazan.drills USING btree (board_id);
CREATE INDEX drills_playbook_id_idx ON kazan.drills USING btree (playbook_id);
CREATE INDEX drills_assignee_id_idx ON kazan.drills USING btree (assignee_id);
CREATE INDEX drills_reviewer_id_idx ON kazan.drills USING btree (reviewer_id);
CREATE INDEX drills_created_by_id_idx ON kazan.drills USING btree (created_by_id);
CREATE INDEX drills_updated_by_id_idx ON kazan.drills USING btree (updated_by_id);

CREATE UNIQUE INDEX tickets_drill_id_open_uk ON kazan.tickets USING btree (drill_id) WHERE drill_id IS NOT NULL AND deleted = FALSE AND status <> 'DONE';
CREATE INDEX tickets_drill_id_idx ON kazan.tickets USING btree (drill_id) WHERE drill_id IS NOT NULL;
CREATE INDEX vulnerabilities_playbook_id_idx ON kazan.vulnerabilities USING btree (playbook_id) WHERE playbook_id IS NOT NULL;
