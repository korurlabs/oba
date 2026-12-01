-- Oba Database Schema - Kaya: Review Agent Plans As Plans
-- V1_2_162__Kaya_Review_Agent_Plans_As_Plans.sql
--
-- A plan an agent run proposes for a ticket is a kaya.plans row of kind
-- AGENT, one per ticket. Its versions are kaya.plan_versions rows and its
-- approval or request for changes is a kaya.plan_feedback row, so people
-- review it where they review every other plan. kaya.plans.ticket_id
-- identifies an AGENT plan, as path identifies a SPEC plan and session_id a
-- SESSION plan; the other kinds keep it NULL.
--
-- kaya.agent_plan_versions holds what an agent run adds to each version of
-- an AGENT plan: the run that submitted it, the repository it is for, the
-- files it may change and the SHA-256 of the ticket text the run read. A
-- build run and the pull request it opens point at the row of the version
-- they build (agent_runs.plan_id, agent_pull_requests.plan_id), as they
-- pointed at kaya.agent_plans before.
--
-- kaya.agent_plans and its state type are dropped. The migration stops when
-- that table holds a row, so no proposed or decided plan is lost silently.
-- With the table empty, agent_runs.plan_id is NULL on every row and
-- kaya.agent_pull_requests is empty (its plan_id is NOT NULL), so the
-- repointed foreign keys hold.
--
-- Delete rules:
--   plans.ticket_id, agent_plan_versions.ticket_id, .agent_user_id and
--       .run_id have no delete rule: an agent plan is the audit trail of what
--       an agent was allowed to build. Tickets and users are soft deleted.
--   agent_plan_versions.plan_id and .plan_version_id ON DELETE CASCADE: the
--       row describes its plan version and goes with it.
--   agent_runs.plan_id ON DELETE SET NULL and agent_pull_requests.plan_id
--       without a delete rule, as they were on kaya.agent_plans.
--
-- Indexes:
--   plans_ticket_id_uk  one plan per ticket; only AGENT plans have a ticket.
--   agent_plan_versions_plan_version_id_uk  one row per plan version.
--   agent_plan_versions_ticket_id_version_number_uk  one row per version
--       number of a ticket, so two submits of one number refuse each other.
--   agent_plan_versions_<column>_idx  every other foreign key.

-- =====================================================
-- 1. Refuse to drop stored agent plans
-- =====================================================

DO $$
DECLARE
    stored_plans BIGINT;
BEGIN
    SELECT count(*) INTO stored_plans FROM kaya.agent_plans;
    IF stored_plans > 0 THEN
        RAISE EXCEPTION 'kaya.agent_plans holds % rows; move them into kaya.plans before this migration', stored_plans;
    END IF;
END
$$;

-- =====================================================
-- 2. Identify AGENT plans by their ticket
-- =====================================================

ALTER TABLE kaya.plans
    ADD COLUMN ticket_id UUID;

ALTER TABLE kaya.plans DROP CONSTRAINT plans_kind_ck;

ALTER TABLE kaya.plans
    ADD CONSTRAINT plans_kind_ck CHECK (
        ((kind = 'SPEC'::plan_plan_kind_enum) AND (path IS NOT NULL) AND (session_id IS NULL) AND (ticket_id IS NULL))
        OR ((kind = 'SESSION'::plan_plan_kind_enum) AND (path IS NULL) AND (session_id IS NOT NULL) AND (ticket_id IS NULL))
        OR ((kind = 'AGENT'::plan_plan_kind_enum) AND (path IS NULL) AND (session_id IS NULL) AND (ticket_id IS NOT NULL))),
    ADD CONSTRAINT plans_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kazan.tickets(id);

CREATE UNIQUE INDEX plans_ticket_id_uk ON kaya.plans USING btree (ticket_id);

-- =====================================================
-- 3. Drop kaya.agent_plans
-- =====================================================

ALTER TABLE kaya.agent_runs DROP CONSTRAINT agent_runs_plan_id_fk;
ALTER TABLE kaya.agent_pull_requests DROP CONSTRAINT agent_pull_requests_plan_id_fk;

DROP TABLE kaya.agent_plans;
DROP TYPE kaya_agent_plan_state_enum;

-- =====================================================
-- 4. Create kaya.agent_plan_versions
-- =====================================================

CREATE TABLE kaya.agent_plan_versions (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    version_number INTEGER NOT NULL,
    repository_full_name VARCHAR(200) NOT NULL,
    ticket_sha256 CHAR(64) NOT NULL,
    file_scope TEXT[] NOT NULL DEFAULT '{}',
    organization_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    agent_user_id UUID NOT NULL,
    run_id UUID NOT NULL,
    plan_id UUID NOT NULL,
    plan_version_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT agent_plan_versions_pk PRIMARY KEY (id),
    CONSTRAINT agent_plan_versions_plan_version_id_uk UNIQUE (plan_version_id),
    CONSTRAINT agent_plan_versions_ticket_id_version_number_uk UNIQUE (ticket_id, version_number),
    CONSTRAINT agent_plan_versions_version_number_ck CHECK (version_number >= 1),
    CONSTRAINT agent_plan_versions_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT agent_plan_versions_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kazan.tickets(id),
    CONSTRAINT agent_plan_versions_agent_user_id_fk FOREIGN KEY (agent_user_id) REFERENCES shrine.users(id),
    CONSTRAINT agent_plan_versions_run_id_fk FOREIGN KEY (run_id) REFERENCES kaya.agent_runs(id),
    CONSTRAINT agent_plan_versions_plan_id_fk FOREIGN KEY (plan_id) REFERENCES kaya.plans(id) ON DELETE CASCADE,
    CONSTRAINT agent_plan_versions_plan_version_id_fk FOREIGN KEY (plan_version_id) REFERENCES kaya.plan_versions(id) ON DELETE CASCADE
);

CREATE INDEX agent_plan_versions_organization_id_idx ON kaya.agent_plan_versions USING btree (organization_id);
CREATE INDEX agent_plan_versions_agent_user_id_idx ON kaya.agent_plan_versions USING btree (agent_user_id);
CREATE INDEX agent_plan_versions_run_id_idx ON kaya.agent_plan_versions USING btree (run_id);
CREATE INDEX agent_plan_versions_plan_id_idx ON kaya.agent_plan_versions USING btree (plan_id);

-- =====================================================
-- 5. Point runs and pull requests at the new rows
-- =====================================================

ALTER TABLE kaya.agent_runs
    ADD CONSTRAINT agent_runs_plan_id_fk FOREIGN KEY (plan_id) REFERENCES kaya.agent_plan_versions(id) ON DELETE SET NULL;

ALTER TABLE kaya.agent_pull_requests
    ADD CONSTRAINT agent_pull_requests_plan_id_fk FOREIGN KEY (plan_id) REFERENCES kaya.agent_plan_versions(id);
