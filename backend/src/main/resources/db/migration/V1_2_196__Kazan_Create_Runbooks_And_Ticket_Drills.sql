-- Oba Database Schema - Kazan: Create Runbooks And Ticket Drills
-- V1_2_196__Kazan_Create_Runbooks_And_Ticket_Drills.sql
--
-- A runbook is a linear checklist for one technical task: a reusable list of steps an agent
-- performs. A drill is an ordinary Kazan ticket of type DRILL: its fields are columns of
-- kazan.tickets (drill_type, drill_runbook_id, drill_interval_months, drill_previous_ticket_id
-- and the five chaos experiment columns). The control a drill exercises is the ticket's own
-- control_id (V1_2_194); there are no drill join tables. There is no drills table. The steps of
-- a runbook are rows of kazan.runbook_steps, ordered by position; an update replaces them as a
-- whole.
--
-- A runbook gets a number and a key (KRBK-07) from the RUNBOOK kind of shrine.key_sequences.
-- It is soft deleted (deleted BOOLEAN): a key once handed out never points elsewhere.
--
-- Drill types (kazan_ticket_drill_type_enum): PROCEDURE_TEST ("can we carry out this task
-- correctly?") requires a runbook and takes no experiment fields; CHAOS_EXPERIMENT ("does the
-- system hold when this breaks?") takes no runbook and requires all five experiment fields:
-- hypothesis, scope, allowed faults, abort conditions and rollback.
--
-- Also here: vulnerabilities.runbook_id (the runbook that responds to a vulnerability), and
-- compliance_evidence_type_ck widened so DRILL evidence, like TICKET evidence, sets ticket_id
-- and no other source.
--
-- Check constraints on kazan.tickets:
--   tickets_drill_ck: a ticket has a drill type exactly when it is of type DRILL.
--   tickets_drill_runbook_ck: drill_runbook_id is set exactly on a PROCEDURE_TEST. IS NOT
--     DISTINCT FROM keeps a ticket without a drill type (null) on the "no runbook" side.
--   tickets_drill_experiment_ck: all five experiment columns are set on a CHAOS_EXPERIMENT and
--     all null on every other ticket, a null drill type included.
--   tickets_drill_hypothesis_ck, _scope_ck, _allowed_faults_ck, _abort_conditions_ck and
--     _rollback_ck: a set value is not blank.
--
-- Delete rules:
--   runbooks_organization_id_fk ON DELETE CASCADE: deleting an organization deletes its
--     runbooks.
--   runbook_steps_runbook_id_fk ON DELETE CASCADE: a step exists only inside its runbook. A
--     soft deleted runbook keeps its steps.
--   the created_by and updated_by foreign keys ON DELETE SET NULL: rows outlive the users who
--     wrote them.
--   tickets_drill_runbook_id_fk NO ACTION: a runbook a drill ticket uses cannot be hard
--     deleted; runbooks are soft deleted and the application refuses to delete one that an
--     open drill ticket uses.
--   tickets_drill_previous_ticket_id_fk ON DELETE SET NULL: hard deleting a finished drill
--     ticket leaves its successor in place with no predecessor.
--   vulnerabilities_runbook_id_organization_id_fk NO ACTION: a referenced runbook cannot be
--     hard deleted.
--
-- Indexes:
--   runbooks_organization_id_number_uk and runbooks_organization_id_key_uk: unique number and
--     key per organization, soft deleted rows included; they also serve the organization_id
--     foreign key and the by-key lookup.
--   runbooks_id_organization_id_uk: target of the composite foreign key that keeps a
--     vulnerability's runbook inside one organization.
--   runbooks_created_by_id_idx and runbooks_updated_by_id_idx: the SET NULL foreign keys.
--   runbook_steps_runbook_id_position_uk: one step per place in a runbook; it leads with
--     runbook_id, so it also serves the foreign key and reads the steps of a runbook in order,
--     and no separate runbook_id index is needed. It is checked at commit, because an update
--     deletes the old steps and inserts the new ones at the same positions in one transaction,
--     in an order the application does not control.
--   tickets_drill_previous_ticket_id_uk: one live successor per ticket, the backstop of two
--     completions racing; it also serves the foreign key check.
--   tickets_drill_runbook_id_idx: the foreign key and the runbook in-use check; partial, most
--     tickets leave it null.
--   vulnerabilities_runbook_id_idx: the foreign key and the usage of a runbook; partial, most
--     rows leave it null.
--   The five experiment columns are read with their ticket and never filtered on: no index.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_ticket_drill_type_enum AS ENUM ('PROCEDURE_TEST', 'CHAOS_EXPERIMENT');

-- =====================================================
-- 2. Create tables
-- =====================================================

-- A runbook: a linear checklist for one technical task, a reusable list of steps an agent performs.
CREATE TABLE kazan.runbooks (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- Sequence number per organization from the RUNBOOK key sequence (shrine.key_sequences); never reused, soft deleted rows included.
    number INTEGER NOT NULL,
    -- Readable key such as KRBK-07: the prefix in force at creation plus the number.
    key VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    description VARCHAR(20000) NULL,
    -- Optimistic locking counter.
    version BIGINT NOT NULL DEFAULT 0,
    created_by_id UUID NULL,
    updated_by_id UUID NULL,
    -- Soft delete flag, so a key once handed out keeps pointing to the same runbook.
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT runbooks_pk PRIMARY KEY (id),
    CONSTRAINT runbooks_organization_id_number_uk UNIQUE (organization_id, number),
    CONSTRAINT runbooks_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT runbooks_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT runbooks_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT runbooks_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT runbooks_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT runbooks_number_ck CHECK (number >= 1),
    CONSTRAINT runbooks_title_ck CHECK (btrim(title) <> '')
);

-- One step of a runbook (one command, API call or click). 1 to 50 steps per runbook (application).
CREATE TABLE kazan.runbook_steps (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    runbook_id UUID NOT NULL,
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
    CONSTRAINT runbook_steps_pk PRIMARY KEY (id),
    CONSTRAINT runbook_steps_runbook_id_position_uk UNIQUE (runbook_id, position) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT runbook_steps_runbook_id_fk FOREIGN KEY (runbook_id) REFERENCES kazan.runbooks (id) ON DELETE CASCADE,
    CONSTRAINT runbook_steps_position_ck CHECK (position >= 0),
    CONSTRAINT runbook_steps_title_ck CHECK (btrim(title) <> ''),
    CONSTRAINT runbook_steps_instructions_ck CHECK (btrim(instructions) <> ''),
    CONSTRAINT runbook_steps_command_ck CHECK (command IS NULL OR btrim(command) <> ''),
    CONSTRAINT runbook_steps_expected_outcome_ck CHECK (btrim(expected_outcome) <> '')
);

-- =====================================================
-- 3. Alter tables that point at the new ones
-- =====================================================

-- The runbook that responds to a vulnerability.
ALTER TABLE kazan.vulnerabilities
    ADD COLUMN runbook_id UUID NULL,
    ADD CONSTRAINT vulnerabilities_runbook_id_organization_id_fk FOREIGN KEY (runbook_id, organization_id) REFERENCES kazan.runbooks (id, organization_id) ON DELETE NO ACTION;

-- The drill fields of a ticket. All null unless the ticket is of type DRILL, and the runbook and
-- chaos experiment fields only on the drill type that takes them.
ALTER TABLE kazan.tickets
    ADD COLUMN drill_type kazan_ticket_drill_type_enum NULL,
    -- The runbook a PROCEDURE_TEST drill carries out; null on every other ticket.
    ADD COLUMN drill_runbook_id UUID NULL,
    -- Months between drills; null is a one-off drill.
    ADD COLUMN drill_interval_months INTEGER NULL,
    -- The finished drill ticket this one succeeds; set only on a successor.
    ADD COLUMN drill_previous_ticket_id UUID NULL,
    -- The chaos experiment, set on a CHAOS_EXPERIMENT drill and null on every other ticket.
    -- Steady state and what should stay true.
    ADD COLUMN drill_hypothesis VARCHAR(2000) NULL,
    -- Allowed targets and environment.
    ADD COLUMN drill_scope VARCHAR(5000) NULL,
    ADD COLUMN drill_allowed_faults VARCHAR(2000) NULL,
    ADD COLUMN drill_abort_conditions VARCHAR(2000) NULL,
    ADD COLUMN drill_rollback VARCHAR(5000) NULL,
    ADD CONSTRAINT tickets_drill_runbook_id_fk FOREIGN KEY (drill_runbook_id) REFERENCES kazan.runbooks (id) ON DELETE NO ACTION,
    ADD CONSTRAINT tickets_drill_previous_ticket_id_fk FOREIGN KEY (drill_previous_ticket_id) REFERENCES kazan.tickets (id) ON DELETE SET NULL,
    ADD CONSTRAINT tickets_drill_ck CHECK ((type = 'DRILL') = (drill_type IS NOT NULL)),
    ADD CONSTRAINT tickets_drill_runbook_ck CHECK ((drill_type IS NOT DISTINCT FROM 'PROCEDURE_TEST') = (drill_runbook_id IS NOT NULL)),
    ADD CONSTRAINT tickets_drill_fields_ck CHECK (type = 'DRILL' OR (drill_interval_months IS NULL AND drill_previous_ticket_id IS NULL)),
    ADD CONSTRAINT tickets_drill_interval_months_ck CHECK (drill_interval_months IS NULL OR drill_interval_months BETWEEN 1 AND 36),
    ADD CONSTRAINT tickets_drill_hypothesis_ck CHECK (drill_hypothesis IS NULL OR btrim(drill_hypothesis) <> ''),
    ADD CONSTRAINT tickets_drill_scope_ck CHECK (drill_scope IS NULL OR btrim(drill_scope) <> ''),
    ADD CONSTRAINT tickets_drill_allowed_faults_ck CHECK (drill_allowed_faults IS NULL OR btrim(drill_allowed_faults) <> ''),
    ADD CONSTRAINT tickets_drill_abort_conditions_ck CHECK (drill_abort_conditions IS NULL OR btrim(drill_abort_conditions) <> ''),
    ADD CONSTRAINT tickets_drill_rollback_ck CHECK (drill_rollback IS NULL OR btrim(drill_rollback) <> ''),
    ADD CONSTRAINT tickets_drill_experiment_ck CHECK (
        (drill_type IS NOT DISTINCT FROM 'CHAOS_EXPERIMENT'
            AND drill_hypothesis IS NOT NULL AND drill_scope IS NOT NULL AND drill_allowed_faults IS NOT NULL
            AND drill_abort_conditions IS NOT NULL AND drill_rollback IS NOT NULL)
        OR (drill_type IS DISTINCT FROM 'CHAOS_EXPERIMENT'
            AND drill_hypothesis IS NULL AND drill_scope IS NULL AND drill_allowed_faults IS NULL
            AND drill_abort_conditions IS NULL AND drill_rollback IS NULL));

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

CREATE INDEX runbooks_created_by_id_idx ON kazan.runbooks USING btree (created_by_id);
CREATE INDEX runbooks_updated_by_id_idx ON kazan.runbooks USING btree (updated_by_id);

CREATE UNIQUE INDEX tickets_drill_previous_ticket_id_uk ON kazan.tickets USING btree (drill_previous_ticket_id) WHERE drill_previous_ticket_id IS NOT NULL AND deleted = FALSE;
CREATE INDEX tickets_drill_runbook_id_idx ON kazan.tickets USING btree (drill_runbook_id) WHERE drill_runbook_id IS NOT NULL;
CREATE INDEX vulnerabilities_runbook_id_idx ON kazan.vulnerabilities USING btree (runbook_id) WHERE runbook_id IS NOT NULL;
