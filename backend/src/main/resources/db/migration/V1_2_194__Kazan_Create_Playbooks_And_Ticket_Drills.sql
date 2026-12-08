-- Oba Database Schema - Kazan: Create Playbooks And Ticket Drills
-- V1_2_194__Kazan_Create_Playbooks_And_Ticket_Drills.sql
--
-- A playbook is a reusable list of steps an agent performs. A drill is an ordinary
-- Kazan ticket of type DRILL: its fields are columns of kazan.tickets (drill_type,
-- drill_playbook_id, drill_interval_months, drill_previous_ticket_id), and the risks and
-- controls it proves are the join tables kazan.ticket_risks and kazan.ticket_controls.
-- There is no drills table. The steps of a playbook are rows of kazan.playbook_steps,
-- ordered by position; an update replaces them as a whole.
--
-- A playbook gets a number and a key (KPBK-07) from the PLAYBOOK kind of
-- shrine.key_sequences. It is soft deleted (deleted BOOLEAN): a key once handed out
-- never points elsewhere.
--
-- Also here: vulnerabilities.playbook_id (the playbook that responds to a vulnerability),
-- and compliance_evidence_type_ck widened so DRILL evidence, like TICKET evidence, sets
-- ticket_id and no other source.
--
-- Delete rules:
--   playbooks_organization_id_fk ON DELETE CASCADE: deleting an organization deletes its
--     playbooks.
--   playbook_steps_playbook_id_fk ON DELETE CASCADE: a step exists only inside its
--     playbook. A soft deleted playbook keeps its steps.
--   the created_by and updated_by foreign keys ON DELETE SET NULL: rows outlive the
--     users who wrote them.
--   tickets_drill_playbook_id_fk NO ACTION: a playbook a drill ticket uses cannot be hard
--     deleted; playbooks are soft deleted and the application refuses to delete one that
--     an open drill ticket uses.
--   tickets_drill_previous_ticket_id_fk ON DELETE SET NULL: hard deleting a finished drill
--     ticket leaves its successor in place with no predecessor.
--   ticket_risks and ticket_controls: both foreign keys ON DELETE CASCADE, so deleting a
--     ticket, a risk or a control deletes only the link row, as the other join tables do.
--   vulnerabilities_playbook_id_organization_id_fk NO ACTION: a referenced playbook
--     cannot be hard deleted.
--
-- Indexes:
--   playbooks_organization_id_number_uk and playbooks_organization_id_key_uk: unique
--     number and key per organization, soft deleted rows included; they also serve the
--     organization_id foreign key and the by-key lookup.
--   playbooks_id_organization_id_uk: target of the composite foreign key that keeps a
--     vulnerability's playbook inside one organization.
--   playbooks_created_by_id_idx and playbooks_updated_by_id_idx: the SET NULL foreign keys.
--   playbook_steps_playbook_id_position_uk: one step per place in a playbook; it leads with
--     playbook_id, so it also serves the foreign key and reads the steps of a playbook in
--     order, and no separate playbook_id index is needed. It is checked at commit, because an
--     update deletes the old steps and inserts the new ones at the same positions in one
--     transaction, in an order the application does not control.
--   tickets_drill_previous_ticket_id_uk: one live successor per ticket, the backstop of two
--     completions racing; it also serves the foreign key check.
--   tickets_drill_playbook_id_idx: the foreign key and the playbook in-use check; partial,
--     most tickets leave it null.
--   ticket_risks_pk and ticket_controls_pk lead with ticket_id and serve its foreign key and
--     the risks and controls of a ticket; ticket_risks_risk_id_idx and
--     ticket_controls_control_id_idx serve the other foreign key and the tickets of a risk
--     or control.
--   vulnerabilities_playbook_id_idx: the foreign key and the usage of a playbook;
--     partial, most rows leave it null.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_ticket_drill_type_enum AS ENUM ('CHAOS_ENGINEERING', 'BACKUP_RESTORE', 'DISASTER_RECOVERY', 'SECURITY_INCIDENT');

-- =====================================================
-- 2. Create tables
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
    CONSTRAINT playbooks_title_ck CHECK (btrim(title) <> '')
);

-- One step of a playbook. 1 to 50 steps per playbook (application).
CREATE TABLE kazan.playbook_steps (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    playbook_id UUID NOT NULL,
    -- Zero-based place of the step in the order the agent works the steps.
    position INTEGER NOT NULL,
    title VARCHAR(255) NOT NULL,
    -- What the agent does, Markdown.
    instructions VARCHAR(5000) NOT NULL,
    -- The shell command the agent runs; null for a step without one.
    command VARCHAR(5000) NULL,
    -- What the agent compares its result with to pass or fail the step.
    expected_outcome VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT playbook_steps_pk PRIMARY KEY (id),
    CONSTRAINT playbook_steps_playbook_id_position_uk UNIQUE (playbook_id, position) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT playbook_steps_playbook_id_fk FOREIGN KEY (playbook_id) REFERENCES kazan.playbooks (id) ON DELETE CASCADE,
    CONSTRAINT playbook_steps_position_ck CHECK (position >= 0),
    CONSTRAINT playbook_steps_title_ck CHECK (btrim(title) <> ''),
    CONSTRAINT playbook_steps_instructions_ck CHECK (btrim(instructions) <> ''),
    CONSTRAINT playbook_steps_command_ck CHECK (command IS NULL OR btrim(command) <> ''),
    CONSTRAINT playbook_steps_expected_outcome_ck CHECK (btrim(expected_outcome) <> '')
);

-- The risks a drill ticket proves treatment for; empty for every other ticket.
CREATE TABLE kazan.ticket_risks (
    ticket_id UUID NOT NULL,
    risk_id UUID NOT NULL,
    CONSTRAINT ticket_risks_pk PRIMARY KEY (ticket_id, risk_id),
    CONSTRAINT ticket_risks_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kazan.tickets (id) ON DELETE CASCADE,
    CONSTRAINT ticket_risks_risk_id_fk FOREIGN KEY (risk_id) REFERENCES kazan.compliance_risks (id) ON DELETE CASCADE
);

-- The controls a drill ticket proves; empty for every other ticket.
CREATE TABLE kazan.ticket_controls (
    ticket_id UUID NOT NULL,
    control_id UUID NOT NULL,
    CONSTRAINT ticket_controls_pk PRIMARY KEY (ticket_id, control_id),
    CONSTRAINT ticket_controls_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kazan.tickets (id) ON DELETE CASCADE,
    CONSTRAINT ticket_controls_control_id_fk FOREIGN KEY (control_id) REFERENCES kazan.compliance_controls (id) ON DELETE CASCADE
);

-- =====================================================
-- 3. Alter tables that point at the new ones
-- =====================================================

-- The playbook that responds to a vulnerability.
ALTER TABLE kazan.vulnerabilities
    ADD COLUMN playbook_id UUID NULL,
    ADD CONSTRAINT vulnerabilities_playbook_id_organization_id_fk FOREIGN KEY (playbook_id, organization_id) REFERENCES kazan.playbooks (id, organization_id) ON DELETE NO ACTION;

-- The drill fields of a ticket. All null unless the ticket is of type DRILL.
ALTER TABLE kazan.tickets
    ADD COLUMN drill_type kazan_ticket_drill_type_enum NULL,
    ADD COLUMN drill_playbook_id UUID NULL,
    -- Months between drills; null is a one-off drill.
    ADD COLUMN drill_interval_months INTEGER NULL,
    -- The finished drill ticket this one succeeds; set only on a successor.
    ADD COLUMN drill_previous_ticket_id UUID NULL,
    ADD CONSTRAINT tickets_drill_playbook_id_fk FOREIGN KEY (drill_playbook_id) REFERENCES kazan.playbooks (id) ON DELETE NO ACTION,
    ADD CONSTRAINT tickets_drill_previous_ticket_id_fk FOREIGN KEY (drill_previous_ticket_id) REFERENCES kazan.tickets (id) ON DELETE SET NULL,
    ADD CONSTRAINT tickets_drill_ck CHECK ((type = 'DRILL') = (drill_type IS NOT NULL AND drill_playbook_id IS NOT NULL)),
    ADD CONSTRAINT tickets_drill_fields_ck CHECK (type = 'DRILL' OR (drill_interval_months IS NULL AND drill_previous_ticket_id IS NULL)),
    ADD CONSTRAINT tickets_drill_interval_months_ck CHECK (drill_interval_months IS NULL OR drill_interval_months BETWEEN 1 AND 36);

-- DRILL evidence cites the drill ticket a person ran, through ticket_id like TICKET evidence.
-- The application checks that the ticket is a DRILL ticket of the organization.
ALTER TABLE kazan.compliance_evidence
    DROP CONSTRAINT compliance_evidence_type_ck,
    ADD CONSTRAINT compliance_evidence_type_ck CHECK (
        (type = 'PULL_REQUEST' AND pull_request_id IS NOT NULL AND ticket_id IS NULL AND backup_run_id IS NULL)
        OR (type IN ('TICKET', 'DRILL') AND ticket_id IS NOT NULL AND pull_request_id IS NULL AND backup_run_id IS NULL)
        OR (type = 'BACKUP_RUN' AND backup_run_id IS NOT NULL AND pull_request_id IS NULL AND ticket_id IS NULL)
        OR (type = 'FILE' AND pull_request_id IS NULL AND ticket_id IS NULL AND backup_run_id IS NULL));

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX playbooks_created_by_id_idx ON kazan.playbooks USING btree (created_by_id);
CREATE INDEX playbooks_updated_by_id_idx ON kazan.playbooks USING btree (updated_by_id);

CREATE UNIQUE INDEX tickets_drill_previous_ticket_id_uk ON kazan.tickets USING btree (drill_previous_ticket_id) WHERE drill_previous_ticket_id IS NOT NULL AND deleted = FALSE;
CREATE INDEX tickets_drill_playbook_id_idx ON kazan.tickets USING btree (drill_playbook_id) WHERE drill_playbook_id IS NOT NULL;
CREATE INDEX ticket_risks_risk_id_idx ON kazan.ticket_risks USING btree (risk_id);
CREATE INDEX ticket_controls_control_id_idx ON kazan.ticket_controls USING btree (control_id);
CREATE INDEX vulnerabilities_playbook_id_idx ON kazan.vulnerabilities USING btree (playbook_id) WHERE playbook_id IS NOT NULL;
