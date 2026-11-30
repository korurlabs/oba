-- Oba Database Schema - Kazan Create Agent Runs
-- V1_2_151__Kazan_Create_Agent_Runs.sql
--
-- Four tables hold the work an agent does on a ticket.
--
-- kazan.agent_workflow_versions holds the published text of an agent workflow,
-- one row per version of a named workflow. A run records the version it was
-- served, so a later publish never rewrites what a run followed.
--
-- kazan.ticket_agent_runs is one run of an agent on a ticket: a plan, a build,
-- a fix of review comments or a fix of a failed check. A run waits QUEUED,
-- is RUNNING while the agent works and ends in one final state. At most one
-- run of a ticket is QUEUED or RUNNING, so a ticket never has two writers.
-- A run records the person who owned its agent when the run was created. An
-- agent can be given to another owner later, and the approval check refuses
-- both that person and the agent's current owner, so handing the agent over
-- does not let its owner at the time approve the run's work alone.
--
-- kazan.ticket_agent_plans holds each plan an agent proposes, one row per
-- version, immutable apart from its decision. At most one version of a ticket
-- is APPROVED.
--
-- kazan.ticket_agent_pull_requests is the pull request a build opened, with the
-- run that opened it, its check state, the counters that cap the automatic
-- rounds, the review comments waiting to be sent to the agent and the hold that
-- keeps oba from firing a run itself. At most one pull request of a ticket is
-- OPEN. The run names exactly which agent opened the pull request, so the
-- approval check can refuse the owner of that agent without inferring the
-- agent from the plan.
--
-- ticket_agent_runs and ticket_agent_plans reference each other (a run belongs
-- to a plan it builds, a plan comes from a run), so the key from the run to the
-- plan is added after both tables exist.
--
-- Delete rules:
--   organization_id foreign keys ON DELETE CASCADE: deleting an organization
--       deletes all of its agent work.
--   ticket_agent_runs.ticket_id ON DELETE SET NULL: a run outlives its deleted
--       ticket as a record of what the agent did.
--   ticket_agent_runs.waiting_for_ticket_id ON DELETE SET NULL: the run stops
--       waiting when the ticket it waited for is gone.
--   ticket_agent_runs.plan_id ON DELETE SET NULL: a run keeps its history when
--       its plan is deleted.
--   ticket_agent_runs.workflow_version_id has no delete rule (the default
--       refuses the delete): a version that a run followed is never deleted.
--   ticket_agent_plans.ticket_id and ticket_agent_pull_requests.ticket_id have
--       no delete rule: a plan with its decision and a pull request link are
--       the audit trail of what an agent was allowed to build and what it
--       opened, so a ticket that has them cannot be hard deleted. Tickets are
--       soft deleted, which keeps both.
--   ticket_agent_plans.run_id, ticket_agent_pull_requests.plan_id and
--       ticket_agent_pull_requests.agent_run_id have no delete rule: a plan
--       keeps the run that proposed it, and a pull request link keeps the plan
--       it was built from and the run that opened it.
--   Every foreign key to shrine.users has no delete rule: users are soft
--       deleted, and an agent run, a plan decision and a publish are audit
--       records that keep their actor, a run also the owner of its agent.
--
-- Indexes:
--   ticket_agent_runs_ticket_id_active_uk  the lock: one QUEUED or RUNNING run
--       per ticket, which also serves the lookup of the active run.
--   ticket_agent_runs_agent_user_id_state_idx  the next QUEUED run of an agent.
--   ticket_agent_runs_ticket_id_kind_created_at_idx  the cap on runs of one
--       kind per ticket.
--   ticket_agent_runs_<column>_idx  every other foreign key.
--   ticket_agent_plans_ticket_id_version_number_uk  one row per version, and
--       the lookup of the plan versions of a ticket.
--   ticket_agent_plans_ticket_id_approved_uk  one APPROVED version per ticket.
--   ticket_agent_plans_<column>_idx  every other foreign key.
--   ticket_agent_pull_requests_repository_full_name_number_uk  one row per
--       pull request. It is on lower(repository_full_name), because GitHub
--       compares repository names ignoring case: two rows that differ only in
--       case would be the same pull request, and the lookup of the run that
--       opened it, which compares the name ignoring case, would find both and
--       fail. Every lookup that compares lower(repository_full_name) and the
--       number uses it.
--   ticket_agent_pull_requests_ticket_id_open_uk  one OPEN pull request per
--       ticket.
--   ticket_agent_pull_requests_ticket_id_idx  the pull requests of a ticket in
--       every state, and the check that refuses a ticket delete.
--   ticket_agent_pull_requests_agent_run_id_idx  the pull requests of a run,
--       and the check that refuses a run delete.
--   ticket_agent_pull_requests_<column>_idx  every other foreign key.
--   agent_workflow_versions_organization_id_name_version_number_uk  one row
--       per version of a workflow.
--   agent_workflow_versions_organization_id_name_active_uk  one active version
--       per workflow of an organization.
--   agent_workflow_versions_published_by_user_id_idx  foreign key.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_ticket_agent_run_kind_enum AS ENUM ('PLAN', 'BUILD', 'FIX', 'CI_FIX');
CREATE TYPE kazan_ticket_agent_run_state_enum AS ENUM ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'TIMED_OUT', 'CANCELLED');
CREATE TYPE kazan_ticket_agent_plan_state_enum AS ENUM ('PROPOSED', 'APPROVED', 'REJECTED', 'SUPERSEDED');
CREATE TYPE kazan_ticket_agent_pull_request_state_enum AS ENUM ('OPEN', 'MERGED', 'CLOSED');
CREATE TYPE kazan_ticket_agent_pull_request_ci_state_enum AS ENUM ('PENDING', 'GREEN', 'RED', 'NONE');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kazan.agent_workflow_versions (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    name VARCHAR(64) NOT NULL,
    version_number INTEGER NOT NULL,
    content TEXT NOT NULL,
    content_sha256 CHAR(64) NOT NULL,
    source_commit CHAR(40) NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE NOT NULL,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    organization_id UUID NOT NULL,
    published_by_user_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT agent_workflow_versions_pk PRIMARY KEY (id),
    CONSTRAINT agent_workflow_versions_organization_id_name_version_number_uk UNIQUE (organization_id, name, version_number),
    CONSTRAINT agent_workflow_versions_name_ck CHECK (name IN ('agent-run-plan', 'agent-run-build', 'agent-run-fix')),
    CONSTRAINT agent_workflow_versions_version_number_ck CHECK (version_number >= 1),
    CONSTRAINT agent_workflow_versions_content_ck CHECK (char_length(content) BETWEEN 1 AND 100000),
    CONSTRAINT agent_workflow_versions_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT agent_workflow_versions_published_by_user_id_fk FOREIGN KEY (published_by_user_id) REFERENCES shrine.users(id)
);

CREATE TABLE kazan.ticket_agent_runs (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    kind kazan_ticket_agent_run_kind_enum NOT NULL,
    state kazan_ticket_agent_run_state_enum NOT NULL DEFAULT 'QUEUED',
    review_comments JSONB,
    fire_status shrine_agent_routine_fire_status_enum,
    fire_count INTEGER NOT NULL DEFAULT 0,
    fired_at TIMESTAMP WITH TIME ZONE,
    session_id VARCHAR(200),
    session_url TEXT,
    failure_reason VARCHAR(64),
    failure_detail TEXT,
    deadline_at TIMESTAMP WITH TIME ZONE,
    started_at TIMESTAMP WITH TIME ZONE,
    finished_at TIMESTAMP WITH TIME ZONE,
    served_title TEXT,
    served_description TEXT,
    served_sha256 CHAR(64),
    organization_id UUID NOT NULL,
    ticket_id UUID,
    agent_user_id UUID NOT NULL,
    agent_owner_user_id UUID NOT NULL,
    plan_id UUID,
    workflow_version_id UUID,
    sent_by_user_id UUID,
    waiting_for_ticket_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ticket_agent_runs_pk PRIMARY KEY (id),
    CONSTRAINT ticket_agent_runs_fire_count_ck CHECK (fire_count >= 0),
    CONSTRAINT ticket_agent_runs_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT ticket_agent_runs_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kazan.tickets(id) ON DELETE SET NULL,
    CONSTRAINT ticket_agent_runs_agent_user_id_fk FOREIGN KEY (agent_user_id) REFERENCES shrine.users(id),
    CONSTRAINT ticket_agent_runs_agent_owner_user_id_fk FOREIGN KEY (agent_owner_user_id) REFERENCES shrine.users(id),
    CONSTRAINT ticket_agent_runs_workflow_version_id_fk FOREIGN KEY (workflow_version_id) REFERENCES kazan.agent_workflow_versions(id),
    CONSTRAINT ticket_agent_runs_sent_by_user_id_fk FOREIGN KEY (sent_by_user_id) REFERENCES shrine.users(id),
    CONSTRAINT ticket_agent_runs_waiting_for_ticket_id_fk FOREIGN KEY (waiting_for_ticket_id) REFERENCES kazan.tickets(id) ON DELETE SET NULL
);

CREATE TABLE kazan.ticket_agent_plans (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    version_number INTEGER NOT NULL,
    repository_full_name VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    content_sha256 CHAR(64) NOT NULL,
    ticket_sha256 CHAR(64) NOT NULL,
    file_scope TEXT[] NOT NULL DEFAULT '{}',
    state kazan_ticket_agent_plan_state_enum NOT NULL DEFAULT 'PROPOSED',
    decided_at TIMESTAMP WITH TIME ZONE,
    decision_comment TEXT,
    organization_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    agent_user_id UUID NOT NULL,
    run_id UUID NOT NULL,
    decided_by_user_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ticket_agent_plans_pk PRIMARY KEY (id),
    CONSTRAINT ticket_agent_plans_ticket_id_version_number_uk UNIQUE (ticket_id, version_number),
    CONSTRAINT ticket_agent_plans_version_number_ck CHECK (version_number >= 1),
    CONSTRAINT ticket_agent_plans_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT ticket_agent_plans_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kazan.tickets(id),
    CONSTRAINT ticket_agent_plans_agent_user_id_fk FOREIGN KEY (agent_user_id) REFERENCES shrine.users(id),
    CONSTRAINT ticket_agent_plans_run_id_fk FOREIGN KEY (run_id) REFERENCES kazan.ticket_agent_runs(id),
    CONSTRAINT ticket_agent_plans_decided_by_user_id_fk FOREIGN KEY (decided_by_user_id) REFERENCES shrine.users(id)
);

ALTER TABLE kazan.ticket_agent_runs
    ADD CONSTRAINT ticket_agent_runs_plan_id_fk FOREIGN KEY (plan_id) REFERENCES kazan.ticket_agent_plans(id) ON DELETE SET NULL;

CREATE TABLE kazan.ticket_agent_pull_requests (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    repository_full_name VARCHAR(200) NOT NULL,
    number INTEGER NOT NULL,
    url TEXT NOT NULL,
    head_branch VARCHAR(255) NOT NULL,
    head_sha CHAR(40),
    author_login VARCHAR(100),
    state kazan_ticket_agent_pull_request_state_enum NOT NULL DEFAULT 'OPEN',
    ci_state kazan_ticket_agent_pull_request_ci_state_enum NOT NULL DEFAULT 'PENDING',
    ci_rounds_used INTEGER NOT NULL DEFAULT 0,
    fix_runs_used INTEGER NOT NULL DEFAULT 0,
    last_counting_event_at TIMESTAMP WITH TIME ZONE,
    fix_pending BOOLEAN NOT NULL DEFAULT FALSE,
    pending_review_comments JSONB,
    head_pushed_at TIMESTAMP WITH TIME ZONE,
    held_run_kind kazan_ticket_agent_run_kind_enum,
    held_paths TEXT[],
    organization_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    plan_id UUID NOT NULL,
    agent_run_id UUID NOT NULL,
    pending_sent_by_user_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ticket_agent_pull_requests_pk PRIMARY KEY (id),
    CONSTRAINT ticket_agent_pull_requests_ci_rounds_used_ck CHECK (ci_rounds_used >= 0),
    CONSTRAINT ticket_agent_pull_requests_fix_runs_used_ck CHECK (fix_runs_used >= 0),
    CONSTRAINT ticket_agent_pull_requests_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT ticket_agent_pull_requests_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kazan.tickets(id),
    CONSTRAINT ticket_agent_pull_requests_plan_id_fk FOREIGN KEY (plan_id) REFERENCES kazan.ticket_agent_plans(id),
    CONSTRAINT ticket_agent_pull_requests_agent_run_id_fk FOREIGN KEY (agent_run_id) REFERENCES kazan.ticket_agent_runs(id),
    CONSTRAINT ticket_agent_pull_requests_pending_sent_by_user_id_fk FOREIGN KEY (pending_sent_by_user_id) REFERENCES shrine.users(id)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX agent_workflow_versions_organization_id_name_active_uk ON kazan.agent_workflow_versions USING btree (organization_id, name) WHERE active = TRUE;
CREATE INDEX agent_workflow_versions_published_by_user_id_idx ON kazan.agent_workflow_versions USING btree (published_by_user_id);

CREATE UNIQUE INDEX ticket_agent_runs_ticket_id_active_uk ON kazan.ticket_agent_runs USING btree (ticket_id) WHERE state IN ('QUEUED', 'RUNNING');
CREATE INDEX ticket_agent_runs_agent_user_id_state_idx ON kazan.ticket_agent_runs USING btree (agent_user_id, state);
CREATE INDEX ticket_agent_runs_ticket_id_kind_created_at_idx ON kazan.ticket_agent_runs USING btree (ticket_id, kind, created_at);
CREATE INDEX ticket_agent_runs_organization_id_idx ON kazan.ticket_agent_runs USING btree (organization_id);
CREATE INDEX ticket_agent_runs_agent_owner_user_id_idx ON kazan.ticket_agent_runs USING btree (agent_owner_user_id);
CREATE INDEX ticket_agent_runs_plan_id_idx ON kazan.ticket_agent_runs USING btree (plan_id) WHERE plan_id IS NOT NULL;
CREATE INDEX ticket_agent_runs_workflow_version_id_idx ON kazan.ticket_agent_runs USING btree (workflow_version_id) WHERE workflow_version_id IS NOT NULL;
CREATE INDEX ticket_agent_runs_sent_by_user_id_idx ON kazan.ticket_agent_runs USING btree (sent_by_user_id) WHERE sent_by_user_id IS NOT NULL;
CREATE INDEX ticket_agent_runs_waiting_for_ticket_id_idx ON kazan.ticket_agent_runs USING btree (waiting_for_ticket_id) WHERE waiting_for_ticket_id IS NOT NULL;

CREATE UNIQUE INDEX ticket_agent_plans_ticket_id_approved_uk ON kazan.ticket_agent_plans USING btree (ticket_id) WHERE state = 'APPROVED';
CREATE INDEX ticket_agent_plans_organization_id_idx ON kazan.ticket_agent_plans USING btree (organization_id);
CREATE INDEX ticket_agent_plans_agent_user_id_idx ON kazan.ticket_agent_plans USING btree (agent_user_id);
CREATE INDEX ticket_agent_plans_run_id_idx ON kazan.ticket_agent_plans USING btree (run_id);
CREATE INDEX ticket_agent_plans_decided_by_user_id_idx ON kazan.ticket_agent_plans USING btree (decided_by_user_id) WHERE decided_by_user_id IS NOT NULL;

CREATE UNIQUE INDEX ticket_agent_pull_requests_repository_full_name_number_uk ON kazan.ticket_agent_pull_requests USING btree (lower(repository_full_name), number);
CREATE UNIQUE INDEX ticket_agent_pull_requests_ticket_id_open_uk ON kazan.ticket_agent_pull_requests USING btree (ticket_id) WHERE state = 'OPEN';
CREATE INDEX ticket_agent_pull_requests_ticket_id_idx ON kazan.ticket_agent_pull_requests USING btree (ticket_id);
CREATE INDEX ticket_agent_pull_requests_agent_run_id_idx ON kazan.ticket_agent_pull_requests USING btree (agent_run_id);
CREATE INDEX ticket_agent_pull_requests_organization_id_idx ON kazan.ticket_agent_pull_requests USING btree (organization_id);
CREATE INDEX ticket_agent_pull_requests_plan_id_idx ON kazan.ticket_agent_pull_requests USING btree (plan_id);
CREATE INDEX ticket_agent_pull_requests_pending_sent_by_user_id_idx ON kazan.ticket_agent_pull_requests USING btree (pending_sent_by_user_id) WHERE pending_sent_by_user_id IS NOT NULL;
