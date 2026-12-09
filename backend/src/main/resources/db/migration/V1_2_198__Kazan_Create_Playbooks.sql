-- Oba Database Schema - Kazan: Create Playbooks
-- V1_2_198__Kazan_Create_Playbooks.sql
--
-- A playbook is the response to one scenario: an ordered list of runbooks, each with the
-- condition under which it is run. The runbooks stay reusable; the playbook owns their order and
-- conditions in kazan.playbook_runbooks. A playbook gets a number and a key (KPBK-03) from the
-- PLAYBOOK kind of shrine.key_sequences and is soft deleted, as a runbook is.
--
-- Links to a playbook:
--   kazan.tickets.incident_playbook_id: the playbook an INCIDENT ticket follows.
--   kazan.tickets.drill_playbook_id: the playbook a drill exercises.
--   kazan.alert_routes.playbook_id: the playbook an alert route attaches to the incidents it opens.
--
-- Drill types now (kazan_ticket_drill_type_enum): PROCEDURE_TEST requires a runbook and no
-- playbook; RESPONSE_EXERCISE requires a playbook and no runbook; CHAOS_EXPERIMENT takes no
-- runbook and at most one playbook as the response under test, plus the five experiment fields.
--
-- Check constraints on kazan.tickets:
--   tickets_drill_playbook_ck: drill_playbook_id is set on a RESPONSE_EXERCISE, free on a
--     CHAOS_EXPERIMENT and null on every other ticket. The CASE has an ELSE that requires null,
--     so a ticket without a drill type (null) falls on the "no playbook" side.
--   tickets_drill_runbook_ck (V1_2_196) stays: the runbook is set exactly on a PROCEDURE_TEST,
--     which also forbids it on RESPONSE_EXERCISE.
--   tickets_drill_experiment_ck (V1_2_196) is unchanged: RESPONSE_EXERCISE takes no experiment
--     fields.
--   tickets_incident_playbook_ck: only an INCIDENT ticket has an incident playbook.
--
-- Delete rules:
--   playbooks_organization_id_fk ON DELETE CASCADE: deleting an organization deletes its
--     playbooks.
--   playbook_runbooks_playbook_id_fk ON DELETE CASCADE: an entry exists only inside its
--     playbook. A soft deleted playbook keeps its entries.
--   playbook_runbooks_runbook_id_fk NO ACTION: a runbook that a playbook lists cannot be hard
--     deleted; runbooks are soft deleted and the application refuses to delete a listed one.
--   the created_by and updated_by foreign keys ON DELETE SET NULL: rows outlive the users who
--     wrote them.
--   tickets_incident_playbook_id_fk and tickets_drill_playbook_id_fk NO ACTION: a playbook a
--     ticket uses cannot be hard deleted.
--   alert_routes_playbook_id_organization_id_fk NO ACTION: a playbook an alert route uses cannot
--     be hard deleted. It is composite so the playbook belongs to the route's organization.
--
-- Indexes:
--   playbooks_organization_id_number_uk and playbooks_organization_id_key_uk: unique number and
--     key per organization, soft deleted rows included; they also serve the organization_id
--     foreign key and the by-key lookup.
--   playbooks_id_organization_id_uk: target of the composite foreign key of the alert route.
--   playbooks_created_by_id_idx and playbooks_updated_by_id_idx: the SET NULL foreign keys.
--   playbook_runbooks_playbook_id_position_uk: one entry per place in a playbook; it leads with
--     playbook_id, so it also serves the foreign key and reads the entries in order. It is
--     checked at commit, because an update deletes the old entries and inserts the new ones at
--     the same positions in one transaction.
--   playbook_runbooks_playbook_id_runbook_id_uk: a runbook appears at most once per playbook.
--   playbook_runbooks_runbook_id_idx: the foreign key and the "playbooks using this runbook"
--     lookup behind the runbook delete refusal.
--   tickets_incident_playbook_id_idx, tickets_drill_playbook_id_idx and
--     alert_routes_playbook_id_idx: the foreign keys and the playbook in-use check; partial,
--     most rows leave the column null.

-- =====================================================
-- 1. Create tables
-- =====================================================

-- A playbook: the response to one scenario, an ordered list of runbooks with their conditions.
CREATE TABLE kazan.playbooks (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- Sequence number per organization from the PLAYBOOK key sequence (shrine.key_sequences); never reused, soft deleted rows included.
    number INTEGER NOT NULL,
    -- Readable key such as KPBK-03: the prefix in force at creation plus the number.
    key VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    -- The scenario the playbook answers, Markdown.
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

-- One runbook of a playbook with the condition under which it is run. 1 to 20 entries per playbook (application).
CREATE TABLE kazan.playbook_runbooks (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    playbook_id UUID NOT NULL,
    runbook_id UUID NOT NULL,
    -- Zero-based place of the runbook in the order the playbook runs them.
    position INTEGER NOT NULL,
    -- When this runbook is run, for example "if the database is unreachable".
    condition VARCHAR(2000) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT playbook_runbooks_pk PRIMARY KEY (id),
    CONSTRAINT playbook_runbooks_playbook_id_position_uk UNIQUE (playbook_id, position) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT playbook_runbooks_playbook_id_runbook_id_uk UNIQUE (playbook_id, runbook_id),
    CONSTRAINT playbook_runbooks_playbook_id_fk FOREIGN KEY (playbook_id) REFERENCES kazan.playbooks (id) ON DELETE CASCADE,
    CONSTRAINT playbook_runbooks_runbook_id_fk FOREIGN KEY (runbook_id) REFERENCES kazan.runbooks (id) ON DELETE NO ACTION,
    CONSTRAINT playbook_runbooks_position_ck CHECK (position >= 0),
    CONSTRAINT playbook_runbooks_condition_ck CHECK (btrim(condition) <> '')
);

-- =====================================================
-- 2. Alter tables that point at the new ones
-- =====================================================

ALTER TABLE kazan.tickets
    -- The playbook an INCIDENT ticket follows.
    ADD COLUMN incident_playbook_id UUID NULL,
    -- The playbook a drill exercises: required on a RESPONSE_EXERCISE, optional on a CHAOS_EXPERIMENT.
    ADD COLUMN drill_playbook_id UUID NULL,
    ADD CONSTRAINT tickets_incident_playbook_id_fk FOREIGN KEY (incident_playbook_id) REFERENCES kazan.playbooks (id) ON DELETE NO ACTION,
    ADD CONSTRAINT tickets_drill_playbook_id_fk FOREIGN KEY (drill_playbook_id) REFERENCES kazan.playbooks (id) ON DELETE NO ACTION,
    ADD CONSTRAINT tickets_incident_playbook_ck CHECK (type = 'INCIDENT' OR incident_playbook_id IS NULL),
    ADD CONSTRAINT tickets_drill_playbook_ck CHECK (
        CASE drill_type
            WHEN 'RESPONSE_EXERCISE' THEN drill_playbook_id IS NOT NULL
            WHEN 'CHAOS_EXPERIMENT' THEN TRUE
            ELSE drill_playbook_id IS NULL
        END);

-- The playbook an alert route attaches to the incidents it opens.
ALTER TABLE kazan.alert_routes
    ADD COLUMN playbook_id UUID NULL,
    ADD CONSTRAINT alert_routes_playbook_id_organization_id_fk FOREIGN KEY (playbook_id, organization_id) REFERENCES kazan.playbooks (id, organization_id) ON DELETE NO ACTION;

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX playbooks_created_by_id_idx ON kazan.playbooks USING btree (created_by_id);
CREATE INDEX playbooks_updated_by_id_idx ON kazan.playbooks USING btree (updated_by_id);

CREATE INDEX playbook_runbooks_runbook_id_idx ON kazan.playbook_runbooks USING btree (runbook_id);

CREATE INDEX tickets_incident_playbook_id_idx ON kazan.tickets USING btree (incident_playbook_id) WHERE incident_playbook_id IS NOT NULL;
CREATE INDEX tickets_drill_playbook_id_idx ON kazan.tickets USING btree (drill_playbook_id) WHERE drill_playbook_id IS NOT NULL;
CREATE INDEX alert_routes_playbook_id_idx ON kazan.alert_routes USING btree (playbook_id) WHERE playbook_id IS NOT NULL;
