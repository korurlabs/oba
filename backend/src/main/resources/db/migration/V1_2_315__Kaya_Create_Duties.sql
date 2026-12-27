-- Oba Database Schema - Kaya: Create Duties
-- V1_2_315__Kaya_Create_Duties.sql
--
-- A standing duty is work an agent repeats on a schedule without a ticket. Kaya
-- keeps each duty with its schedules, and a run of a duty is an agent run that
-- names the duty instead of a ticket.
--
-- workflow_name is a name of lower-case letters, digits and hyphens, never a
-- path. The pattern ends at the end of the string, so a trailing line break is
-- refused too. weekday (1 Monday to 7 Sunday) is set exactly for a WEEKLY
-- schedule and day_of_month exactly for a MONTHLY one.
--
-- A run has the kind DUTY exactly when it has a duty, never has both a duty and
-- a ticket, and at most one run of a duty is QUEUED or RUNNING. The view
-- kazan.ticket_agent_runs keeps its columns.
--
-- Delete rules:
--   duties_organization_id_fk ON DELETE CASCADE: deleting an organization
--     deletes its duties, and through duty_schedules_duty_id_fk their
--     schedules. It deletes their runs through agent_runs_organization_id_fk.
--   agent_runs_duty_id_fk and the user and repository keys of a duty have no
--     delete rule: a duty itself is never deleted, and a user or repository a
--     duty names cannot be deleted on its own.
--
-- Indexes:
--   Every foreign key has one. agent_runs_duty_id_created_at_idx serves the
--     runs of a duty by age and the duty foreign key of a run.
--   agent_runs_duty_id_active_uk refuses a second open run of a duty.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kaya_duty_status_enum AS ENUM ('ACTIVE', 'PAUSED', 'STOPPED');
CREATE TYPE kaya_duty_schedule_type_enum AS ENUM ('DAILY', 'WEEKLY', 'MONTHLY');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kaya.duties (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    name VARCHAR(120) NOT NULL,
    goal VARCHAR(4000) NOT NULL,
    workflow_name VARCHAR(64) NOT NULL,
    max_runs_per_day INTEGER NOT NULL,
    status kaya_duty_status_enum NOT NULL DEFAULT 'STOPPED',
    organization_id UUID NOT NULL,
    agent_user_id UUID NOT NULL,
    named_user_id UUID NOT NULL,
    approver_user_id UUID NOT NULL,
    repository_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT duties_pk PRIMARY KEY (id),
    CONSTRAINT duties_workflow_name_ck CHECK ((workflow_name ~ '^[a-z0-9][a-z0-9-]{0,63}$')),
    CONSTRAINT duties_max_runs_per_day_ck CHECK ((max_runs_per_day BETWEEN 1 AND 10)),
    CONSTRAINT duties_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT duties_agent_user_id_fk FOREIGN KEY (agent_user_id) REFERENCES shrine.users(id),
    CONSTRAINT duties_named_user_id_fk FOREIGN KEY (named_user_id) REFERENCES shrine.users(id),
    CONSTRAINT duties_approver_user_id_fk FOREIGN KEY (approver_user_id) REFERENCES shrine.users(id),
    CONSTRAINT duties_repository_id_fk FOREIGN KEY (repository_id) REFERENCES kaya.repositories(id)
);

CREATE TABLE kaya.duty_schedules (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    type kaya_duty_schedule_type_enum NOT NULL,
    local_time TIME NOT NULL,
    weekday INTEGER,
    day_of_month INTEGER,
    duty_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT duty_schedules_pk PRIMARY KEY (id),
    CONSTRAINT duty_schedules_weekday_ck CHECK ((
        (type = 'WEEKLY') = (weekday IS NOT NULL) AND (weekday IS NULL OR weekday BETWEEN 1 AND 7)
    )),
    CONSTRAINT duty_schedules_day_of_month_ck CHECK ((
        (type = 'MONTHLY') = (day_of_month IS NOT NULL) AND (day_of_month IS NULL OR day_of_month BETWEEN 1 AND 31)
    )),
    CONSTRAINT duty_schedules_duty_id_fk FOREIGN KEY (duty_id) REFERENCES kaya.duties(id) ON DELETE CASCADE
);

-- =====================================================
-- 3. Add the duty of an agent run
-- =====================================================

ALTER TABLE kaya.agent_runs
    ADD COLUMN duty_id UUID,
    ADD CONSTRAINT agent_runs_duty_id_fk FOREIGN KEY (duty_id) REFERENCES kaya.duties(id),
    ADD CONSTRAINT agent_runs_kind_duty_id_ck CHECK (((kind = 'DUTY') = (duty_id IS NOT NULL))),
    ADD CONSTRAINT agent_runs_duty_id_ticket_id_ck CHECK ((duty_id IS NULL OR ticket_id IS NULL));

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX duties_organization_id_idx ON kaya.duties USING btree (organization_id);
CREATE INDEX duties_agent_user_id_idx ON kaya.duties USING btree (agent_user_id);
CREATE INDEX duties_named_user_id_idx ON kaya.duties USING btree (named_user_id);
CREATE INDEX duties_approver_user_id_idx ON kaya.duties USING btree (approver_user_id);
CREATE INDEX duties_repository_id_idx ON kaya.duties USING btree (repository_id);
CREATE INDEX duty_schedules_duty_id_idx ON kaya.duty_schedules USING btree (duty_id);

CREATE UNIQUE INDEX agent_runs_duty_id_active_uk ON kaya.agent_runs USING btree (duty_id) WHERE (state IN ('QUEUED', 'RUNNING'));
CREATE INDEX agent_runs_duty_id_created_at_idx ON kaya.agent_runs USING btree (duty_id, created_at) WHERE (duty_id IS NOT NULL);
