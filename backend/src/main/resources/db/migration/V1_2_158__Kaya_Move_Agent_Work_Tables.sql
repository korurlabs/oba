-- Oba Database Schema - Kaya Move Agent Work Tables
-- V1_2_158__Kaya_Move_Agent_Work_Tables.sql
--
-- The work an agent does on a ticket belongs to Kaya, which manages agents,
-- while Kazan keeps the tickets, pull requests and chat the work refers to.
-- This gives agent work its shape in schema kaya, and keeps the previous
-- release (v0.7.6) working on the new schema.
--
-- Why the previous release must keep working: the API migrates the database
-- when it starts, and a rolling update starts the new pod before the old one
-- stops, so for a short time the previous release runs on this schema; and
-- Flyway never rolls back, so a rollback runs it on this schema for good. The
-- previous release reads kazan.ticket_agent_runs inside every move of a ticket
-- to DONE, every ticket delete and every pull request approval check, so a
-- missing table would fail those actions for every user, not only for people
-- who use agents. Nothing that release uses is dropped or renamed here; the
-- release after this one does that (see "Left for a later release").
--
-- Moved with their rows, under names without the ticket_ prefix:
--
--   kazan.ticket_agent_runs           -> kaya.agent_runs
--   kazan.ticket_agent_pull_requests  -> kaya.agent_pull_requests
--
-- ALTER TABLE ... SET SCHEMA moves a table with its rows, constraints and
-- indexes, and every foreign key that points at it follows, so no row is
-- copied. The enum types live outside both schemas and are only renamed; the
-- previous release maps them by value and never names them.
--
-- The old names stay as views over the moved tables, in the old column order,
-- with every old column. A view over one table, selecting plain columns, is
-- automatically updatable in PostgreSQL, so the previous release's INSERT,
-- UPDATE and SELECT through the old name read and write the same rows the
-- new code reads and writes. A column the view does not list (the columns
-- added below) takes the default of the table on an insert through the view.
-- PostgreSQL 16, CREATE VIEW, Updatable Views: "Simple views are automatically
-- updatable: the system will allow INSERT, UPDATE and DELETE statements to be
-- used on the view in the same way as on a regular table."
-- The one index the previous release matches by name when it refuses a second
-- open run for a ticket, ticket_agent_runs_ticket_id_active_uk, keeps its name,
-- because a violation reports the name of the index itself.
--
-- Kept in place, not moved, because the previous release reads and writes them:
--
--   kazan.ticket_agent_plans       a plan an agent run proposes for a ticket.
--   kazan.agent_workflow_versions  the workflow texts the previous release
--                                  published. The run's workflow_version_id
--                                  column stays; its foreign key and index,
--                                  which only checked and found it, are gone.
--
-- A plan is a kaya.plans row of kind AGENT, one per ticket; its versions are
-- kaya.plan_versions rows and its approval or request for changes is a
-- kaya.plan_feedback row, so people review it where they review every other
-- plan. Every row of kazan.ticket_agent_plans is imported as such a row by
-- kaya.import_agent_plan, and a trigger imports each row the previous release
-- writes afterwards, so a plan proposed or decided during the rollout reaches
-- the new code too. The imported version keeps the ID of the old row, which
-- is the ID the moved runs and pull requests already hold in plan_id, so
-- those references stay valid and now point at kaya.agent_plan_versions. A
-- plan that the new code writes does not exist for the previous release;
-- after a rollback it sees that run as one without a plan. A repository a
-- plan names that Kaya does not list yet is added to the list, so the plan
-- is listed under it. Nothing in this migration stops on the number of rows.
--
-- The workflow texts have no counterpart in the new code: an agent run
-- follows the workflow at .agents/workflows/agent-run-plan.md,
-- agent-run-build.md or agent-run-fix.md that the repository's signed release
-- delivers, so the table is read by nothing but the previous release and is
-- kept untouched.
--
-- A trigger on kazan.ticket_agent_plans keeps the two releases consistent
-- while both can run: it imports every plan row as described above.
--
-- Left for a later release, once no release before this one is run or rolled
-- back to: drop that trigger, its functions, the two views, the column
-- kaya.agent_runs.workflow_version_id, kazan.ticket_agent_plans with its enum type, and
-- kazan.agent_workflow_versions; rename the index
-- ticket_agent_runs_ticket_id_active_uk to agent_runs_ticket_id_active_uk and
-- switch AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT to it in the same release.
--
-- Added:
--
--   kaya.plans.ticket_id identifies an AGENT plan, as path identifies a SPEC
--       plan and session_id a SESSION plan; the other kinds keep it NULL.
--   kaya.agent_plan_versions holds what an agent run adds to each version of
--       an AGENT plan: the run that submitted it, the repository it is for,
--       the files it may change and the SHA-256 of the ticket text the run
--       read. A build run and the pull request it opens point at the row of
--       the version they build (agent_runs.plan_id, agent_pull_requests.plan_id).
--   kaya.agent_pull_requests.conflict_head_sha holds the head commit on which
--       oba last reported merge conflicts of an agent run's pull request.
--       GitHub sends no event when a push to the base branch puts a pull
--       request in conflict, so the sweep that reads each open pull request
--       every few minutes finds it, posts a failing check run on the head and
--       comments on the ticket. The sweep reads the same conflict again on its
--       next pass; this column makes it report each head once, and a new head
--       that still conflicts is reported again. NULL on every existing row and
--       until the first report.
--   kaya.agent_pull_requests.agent_config_head_sha holds the first head commit
--       of an agent run's pull request on which oba found the pull request
--       changing agent configuration: the files that steer the next agent
--       working in the repository. oba lists the changed files of every head a
--       push or a sweep moves the pull request to, and of the head the sweep
--       finds. Once set it is never cleared, because a later head that undoes
--       the change does not undo what the earlier head's CI already ran: oba
--       refuses the agent's pushes to the pull request from then on, comments
--       on the ticket once, and posts a failing check run on that head and on
--       every later head, so the person who approves sees it. NULL on every
--       existing row and while no head changed agent configuration.
--   kaya.agent_pull_requests.push_allowed_at holds the time oba last allowed
--       the agent a push to the pull request's head branch, when its session
--       asked before the push. Each head move oba counts must find an
--       allowance given since the move before it, and the move uses it up.
--       NULL on every existing row and until the first allowance.
--   kaya.agent_pull_requests.unchecked_push_head_sha holds the first head
--       commit that reached the pull request without such an allowance: a
--       push that skipped the session's check, or a person's push. oba does
--       not refuse pushes for it; it comments on the ticket once and posts a
--       failing check run on that head and on every later head. NULL on every
--       existing row and while every counted head move was allowed.
--   kaya.agent_pull_requests.not_checked_head_sha holds the head commit
--       GitHub last reported for the pull request when oba could not check
--       it: the call that lists its changed files failed, for example because
--       GitHub was down or the App lacks the permission. The head does not
--       move and the push does not count, but this row is committed, and oba
--       refuses the agent's pushes to the pull request while it is set, so
--       the push cap and the agent configuration check cannot be passed by
--       pushing while GitHub cannot be read. The sweep reads the head again
--       every few minutes and clears the column once a read succeeds. NULL on
--       every existing row and while every head oba saw was checked.
--   kaya.agent_pull_request_deliveries records each GitHub webhook delivery
--       that changed a pull request an agent run opened: a push, a merge or
--       close, or a finished workflow run.
--       GitHub sends a delivery again with the same delivery ID when it is
--       redelivered by hand or by a retry. The row is written in the
--       transaction that applies the delivery, and github_delivery_id is
--       unique, so a redelivery finds its row and changes nothing twice: an
--       old push never moves the head back and a finished workflow run never
--       posts its CI verdict twice. A delivery whose change fails rolls its
--       row back with it, so a redelivery applies it then.
--
-- Every ticket_id column (agent_runs, agent_pull_requests, plans,
-- agent_plan_versions) and agent_runs.waiting_for_ticket_id holds the ID of a
-- kazan.tickets row as a plain UUID, without a foreign key, like every other
-- ID one app keeps of another app's row: a Kaya table keeps no foreign key
-- into Kazan's schema, and Kaya reads a ticket through Kazan's code when it
-- needs one. The indexes on these columns stay.
--
-- Delete rules:
--   organization_id foreign keys ON DELETE CASCADE: deleting an organization
--       deletes all of its agent work.
--   agent_runs.plan_id ON DELETE SET NULL: a run keeps its history when its
--       plan version is deleted.
--   The ticket IDs have no foreign key and so no delete rule: Kazan only
--       marks a deleted ticket, and a run, a plan with its decision and a pull
--       request link keep naming it as the audit trail of what an agent was
--       allowed to build and what it did.
--   agent_pull_requests.plan_id and agent_pull_requests.agent_run_id have no
--       delete rule: a pull request link keeps the plan version it was built
--       from and the run that opened it.
--   agent_plan_versions.run_id ON DELETE CASCADE: a plan version belongs to
--       the run that proposed it and goes with it. Deleting a run is rare: the
--       previous release deletes runs only through the organization cascade,
--       and no code of this release deletes one.
--   agent_plan_versions.plan_id and .plan_version_id ON DELETE CASCADE: the
--       row describes its plan version and goes with it.
--   agent_pull_request_deliveries.agent_pull_request_id ON DELETE CASCADE: the
--       record only serves the pull request row it changed.
--   Every foreign key to shrine.users has no delete rule: users are soft
--       deleted, and an agent run and a plan version are audit records that
--       keep their actor, a run also the owner of its agent.
--
-- Indexes:
--   plans_ticket_id_uk  one plan per ticket; only AGENT plans have a ticket.
--   agent_plan_versions_plan_version_id_uk  one row per plan version.
--   agent_plan_versions_ticket_id_version_number_uk  one row per version
--       number of a ticket, so two submits of one number refuse each other.
--   agent_pull_request_deliveries_github_delivery_id_uk  idempotent delivery.
--   <table>_<column>_idx  every other foreign key. The moved tables keep the
--       indexes they had, renamed.


-- =====================================================
-- 1. Move tables
-- =====================================================

ALTER TABLE kazan.ticket_agent_runs           SET SCHEMA kaya;
ALTER TABLE kazan.ticket_agent_pull_requests  SET SCHEMA kaya;

ALTER TABLE kaya.ticket_agent_runs           RENAME TO agent_runs;
ALTER TABLE kaya.ticket_agent_pull_requests  RENAME TO agent_pull_requests;

-- =====================================================
-- 2. Rename enum types
-- =====================================================

ALTER TYPE kazan_ticket_agent_run_kind_enum               RENAME TO kaya_agent_run_kind_enum;
ALTER TYPE kazan_ticket_agent_run_state_enum              RENAME TO kaya_agent_run_state_enum;
ALTER TYPE kazan_ticket_agent_pull_request_state_enum     RENAME TO kaya_agent_pull_request_state_enum;
ALTER TYPE kazan_ticket_agent_pull_request_ci_state_enum  RENAME TO kaya_agent_pull_request_ci_state_enum;

-- =====================================================
-- 3. Drop the moved tables' foreign keys into Kazan
-- =====================================================

ALTER TABLE kaya.agent_runs DROP CONSTRAINT ticket_agent_runs_ticket_id_fk;
ALTER TABLE kaya.agent_runs DROP CONSTRAINT ticket_agent_runs_waiting_for_ticket_id_fk;
ALTER TABLE kaya.agent_runs DROP CONSTRAINT ticket_agent_runs_plan_id_fk;
ALTER TABLE kaya.agent_pull_requests DROP CONSTRAINT ticket_agent_pull_requests_ticket_id_fk;
ALTER TABLE kaya.agent_pull_requests DROP CONSTRAINT ticket_agent_pull_requests_plan_id_fk;

-- A Kaya table keeps no foreign key into Kazan's schema; the ticket IDs stay as plain UUIDs with their indexes.
-- The plan keys are added again after the import below, pointing at Kaya's plan versions. The column
-- workflow_version_id stays for the previous release, which writes the ID of a workflow text into it; with the
-- key gone the column only holds that ID.
ALTER TABLE kaya.agent_runs DROP CONSTRAINT ticket_agent_runs_workflow_version_id_fk;
DROP INDEX kaya.ticket_agent_runs_workflow_version_id_idx;

-- =====================================================
-- 4. Rename constraints
-- =====================================================

ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_pk TO agent_runs_pk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_fire_count_ck TO agent_runs_fire_count_ck;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_organization_id_fk TO agent_runs_organization_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_agent_user_id_fk TO agent_runs_agent_user_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_agent_owner_user_id_fk TO agent_runs_agent_owner_user_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_sent_by_user_id_fk TO agent_runs_sent_by_user_id_fk;

ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_pk TO agent_pull_requests_pk;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_ci_rounds_used_ck TO agent_pull_requests_ci_rounds_used_ck;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_fix_runs_used_ck TO agent_pull_requests_fix_runs_used_ck;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_organization_id_fk TO agent_pull_requests_organization_id_fk;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_agent_run_id_fk TO agent_pull_requests_agent_run_id_fk;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_pending_sent_by_user_id_fk TO agent_pull_requests_pending_sent_by_user_id_fk;

-- =====================================================
-- 5. Rename indexes
-- =====================================================

-- ticket_agent_runs_ticket_id_active_uk keeps its name, see the header.
ALTER INDEX kaya.ticket_agent_runs_agent_user_id_state_idx RENAME TO agent_runs_agent_user_id_state_idx;
ALTER INDEX kaya.ticket_agent_runs_ticket_id_kind_created_at_idx RENAME TO agent_runs_ticket_id_kind_created_at_idx;
ALTER INDEX kaya.ticket_agent_runs_organization_id_idx RENAME TO agent_runs_organization_id_idx;
ALTER INDEX kaya.ticket_agent_runs_agent_owner_user_id_idx RENAME TO agent_runs_agent_owner_user_id_idx;
ALTER INDEX kaya.ticket_agent_runs_plan_id_idx RENAME TO agent_runs_plan_id_idx;
ALTER INDEX kaya.ticket_agent_runs_sent_by_user_id_idx RENAME TO agent_runs_sent_by_user_id_idx;
ALTER INDEX kaya.ticket_agent_runs_waiting_for_ticket_id_idx RENAME TO agent_runs_waiting_for_ticket_id_idx;

ALTER INDEX kaya.ticket_agent_pull_requests_repository_full_name_number_uk RENAME TO agent_pull_requests_repository_full_name_number_uk;
ALTER INDEX kaya.ticket_agent_pull_requests_ticket_id_open_uk RENAME TO agent_pull_requests_ticket_id_open_uk;
ALTER INDEX kaya.ticket_agent_pull_requests_ticket_id_idx RENAME TO agent_pull_requests_ticket_id_idx;
ALTER INDEX kaya.ticket_agent_pull_requests_agent_run_id_idx RENAME TO agent_pull_requests_agent_run_id_idx;
ALTER INDEX kaya.ticket_agent_pull_requests_organization_id_idx RENAME TO agent_pull_requests_organization_id_idx;
ALTER INDEX kaya.ticket_agent_pull_requests_plan_id_idx RENAME TO agent_pull_requests_plan_id_idx;
ALTER INDEX kaya.ticket_agent_pull_requests_pending_sent_by_user_id_idx RENAME TO agent_pull_requests_pending_sent_by_user_id_idx;

-- =====================================================
-- 6. Add columns
-- =====================================================

ALTER TABLE kaya.agent_runs
    ADD COLUMN release_number INTEGER,
    ADD CONSTRAINT agent_runs_release_number_ck CHECK (release_number IS NULL OR release_number >= 1);

ALTER TABLE kaya.agent_pull_requests
    ADD COLUMN conflict_head_sha CHAR(40),
    ADD COLUMN agent_config_head_sha CHAR(40),
    ADD COLUMN push_allowed_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN unchecked_push_head_sha CHAR(40),
    ADD COLUMN not_checked_head_sha CHAR(40);

-- =====================================================
-- 7. Identify AGENT plans by their ticket
-- =====================================================

ALTER TABLE kaya.plans
    ADD COLUMN ticket_id UUID;

ALTER TABLE kaya.plans DROP CONSTRAINT plans_kind_ck;

ALTER TABLE kaya.plans
    ADD CONSTRAINT plans_kind_ck CHECK (
        ((kind = 'SPEC'::plan_plan_kind_enum) AND (path IS NOT NULL) AND (session_id IS NULL) AND (ticket_id IS NULL))
        OR ((kind = 'SESSION'::plan_plan_kind_enum) AND (path IS NULL) AND (session_id IS NOT NULL) AND (ticket_id IS NULL))
        OR ((kind = 'AGENT'::plan_plan_kind_enum) AND (path IS NULL) AND (session_id IS NULL) AND (ticket_id IS NOT NULL)));

CREATE UNIQUE INDEX plans_ticket_id_uk ON kaya.plans USING btree (ticket_id);

-- =====================================================
-- 8. Create tables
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
    CONSTRAINT agent_plan_versions_agent_user_id_fk FOREIGN KEY (agent_user_id) REFERENCES shrine.users(id),
    CONSTRAINT agent_plan_versions_run_id_fk FOREIGN KEY (run_id) REFERENCES kaya.agent_runs(id) ON DELETE CASCADE,
    CONSTRAINT agent_plan_versions_plan_id_fk FOREIGN KEY (plan_id) REFERENCES kaya.plans(id) ON DELETE CASCADE,
    CONSTRAINT agent_plan_versions_plan_version_id_fk FOREIGN KEY (plan_version_id) REFERENCES kaya.plan_versions(id) ON DELETE CASCADE
);

CREATE TABLE kaya.agent_pull_request_deliveries (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    github_delivery_id VARCHAR(64) NOT NULL,
    event VARCHAR(64) NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL,
    organization_id UUID NOT NULL,
    agent_pull_request_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT agent_pull_request_deliveries_pk PRIMARY KEY (id),
    CONSTRAINT agent_pull_request_deliveries_github_delivery_id_uk UNIQUE (github_delivery_id),
    CONSTRAINT agent_pull_request_deliveries_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT agent_pull_request_deliveries_agent_pull_request_id_fk FOREIGN KEY (agent_pull_request_id) REFERENCES kaya.agent_pull_requests(id) ON DELETE CASCADE
);

-- =====================================================
-- 9. Create indexes
-- =====================================================

CREATE INDEX agent_plan_versions_organization_id_idx ON kaya.agent_plan_versions USING btree (organization_id);
CREATE INDEX agent_plan_versions_agent_user_id_idx ON kaya.agent_plan_versions USING btree (agent_user_id);
CREATE INDEX agent_plan_versions_run_id_idx ON kaya.agent_plan_versions USING btree (run_id);
CREATE INDEX agent_plan_versions_plan_id_idx ON kaya.agent_plan_versions USING btree (plan_id);

CREATE INDEX agent_pull_request_deliveries_organization_id_idx ON kaya.agent_pull_request_deliveries USING btree (organization_id);
CREATE INDEX agent_pull_request_deliveries_agent_pull_request_id_idx ON kaya.agent_pull_request_deliveries USING btree (agent_pull_request_id);

-- =====================================================
-- 10. Import the plans of the previous release
-- =====================================================

-- Imports one row of kazan.ticket_agent_plans into the plan of its ticket, and can run again for the same
-- row: a version that was imported is left as it is, a decision is imported once, and the plan takes its
-- state from this row only when no newer version exists.
CREATE FUNCTION kaya.import_agent_plan(old_plan_id UUID) RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE
    old_plan kazan.ticket_agent_plans%ROWTYPE;
    imported_plan_id UUID;
    imported_version_id UUID;
    imported_repository_id UUID;
    plan_remote_url TEXT;
    ticket_title TEXT;
    plan_latest_number INTEGER;
BEGIN
    SELECT * INTO old_plan FROM kazan.ticket_agent_plans WHERE id = old_plan_id;
    IF NOT FOUND THEN
        RETURN;
    END IF;

    SELECT left(title, 300) INTO ticket_title FROM kazan.tickets WHERE id = old_plan.ticket_id;

    plan_remote_url := lower('github.com/' || old_plan.repository_full_name);
    INSERT INTO kaya.repositories (organization_id, name, remote_url)
    VALUES (old_plan.organization_id, left(regexp_replace(old_plan.repository_full_name, '^.*/', ''), 100), plan_remote_url)
    ON CONFLICT ON CONSTRAINT repositories_organization_id_remote_url_uk DO NOTHING;
    SELECT id INTO imported_repository_id FROM kaya.repositories
    WHERE organization_id = old_plan.organization_id AND repositories.remote_url = plan_remote_url;

    SELECT id, latest_version_number INTO imported_plan_id, plan_latest_number
    FROM kaya.plans WHERE ticket_id = old_plan.ticket_id;
    IF imported_plan_id IS NULL THEN
        INSERT INTO kaya.plans (organization_id, repository_id, kind, ticket_id, title, user_id, last_changed_at)
        VALUES (old_plan.organization_id, imported_repository_id, 'AGENT', old_plan.ticket_id, ticket_title,
                old_plan.agent_user_id, old_plan.created_at)
        RETURNING id, latest_version_number INTO imported_plan_id, plan_latest_number;
    END IF;

    SELECT plan_version_id INTO imported_version_id FROM kaya.agent_plan_versions WHERE id = old_plan.id;
    IF imported_version_id IS NULL THEN
        INSERT INTO kaya.plan_versions (plan_id, number, source, content, content_sha256, line_count, captured_at)
        VALUES (imported_plan_id, old_plan.version_number, 'AGENT_RUN', left(old_plan.content, 200000),
                old_plan.content_sha256,
                GREATEST(1, array_length(regexp_split_to_array(old_plan.content, E'\r?\n'), 1)),
                old_plan.created_at)
        RETURNING id INTO imported_version_id;

        INSERT INTO kaya.agent_plan_versions
            (id, version_number, repository_full_name, ticket_sha256, file_scope, organization_id, ticket_id,
             agent_user_id, run_id, plan_id, plan_version_id, created_at, updated_at)
        VALUES (old_plan.id, old_plan.version_number, old_plan.repository_full_name, old_plan.ticket_sha256,
                old_plan.file_scope, old_plan.organization_id, old_plan.ticket_id, old_plan.agent_user_id,
                old_plan.run_id, imported_plan_id, imported_version_id, old_plan.created_at, now());
    END IF;

    IF old_plan.state IN ('APPROVED', 'REJECTED') AND old_plan.decided_by_user_id IS NOT NULL
       AND NOT EXISTS (SELECT 1 FROM kaya.plan_feedback
                       WHERE version_id = imported_version_id AND decision IN ('APPROVE', 'REQUEST_CHANGES')) THEN
        INSERT INTO kaya.plan_feedback (plan_id, version_id, reviewer_id, decision, comment, created_at, updated_at)
        VALUES (imported_plan_id, imported_version_id, old_plan.decided_by_user_id,
                CASE old_plan.state WHEN 'APPROVED' THEN 'APPROVE' ELSE 'REQUEST_CHANGES' END::plan_plan_feedback_decision_enum,
                CASE old_plan.state
                    WHEN 'APPROVED' THEN NULLIF(left(old_plan.decision_comment, 4000), '')
                    ELSE COALESCE(NULLIF(left(old_plan.decision_comment, 4000), ''), 'Changes requested.')
                END,
                COALESCE(old_plan.decided_at, now()), now());
        UPDATE kaya.plans SET open_feedback_count = open_feedback_count + 1 WHERE id = imported_plan_id;
    END IF;

    IF old_plan.version_number >= plan_latest_number THEN
        UPDATE kaya.plans
        SET latest_version_number = old_plan.version_number,
            review_state = CASE old_plan.state
                WHEN 'APPROVED' THEN 'APPROVED'
                WHEN 'REJECTED' THEN 'CHANGES_REQUESTED'
                ELSE 'OPEN'
            END::plan_plan_review_state_enum,
            repository_id = imported_repository_id,
            user_id = old_plan.agent_user_id,
            last_changed_at = GREATEST(last_changed_at, COALESCE(old_plan.decided_at, old_plan.created_at)),
            updated_at = now()
        WHERE id = imported_plan_id;
    END IF;
END
$$;

CREATE FUNCTION kaya.import_agent_plan_of_row() RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM kaya.import_agent_plan(NEW.id);
    RETURN NEW;
END
$$;

DO $$
DECLARE
    old_plan_id UUID;
BEGIN
    FOR old_plan_id IN SELECT id FROM kazan.ticket_agent_plans ORDER BY ticket_id, version_number LOOP
        PERFORM kaya.import_agent_plan(old_plan_id);
    END LOOP;
END
$$;

CREATE TRIGGER ticket_agent_plans_import_trg
    AFTER INSERT OR UPDATE ON kazan.ticket_agent_plans
    FOR EACH ROW EXECUTE FUNCTION kaya.import_agent_plan_of_row();

-- Runs and pull requests point at the imported versions, which keep the IDs of the rows they replace, so the
-- keys are added after the import.
ALTER TABLE kaya.agent_runs
    ADD CONSTRAINT agent_runs_plan_id_fk FOREIGN KEY (plan_id) REFERENCES kaya.agent_plan_versions(id) ON DELETE SET NULL;

ALTER TABLE kaya.agent_pull_requests
    ADD CONSTRAINT agent_pull_requests_plan_id_fk FOREIGN KEY (plan_id) REFERENCES kaya.agent_plan_versions(id);

-- =====================================================
-- 11. The old names, for the previous release
-- =====================================================

CREATE VIEW kazan.ticket_agent_runs AS
SELECT id, kind, state, review_comments, fire_status, fire_count, fired_at, session_id, session_url,
       failure_reason, failure_detail, deadline_at, started_at, finished_at, served_title, served_description,
       served_sha256, organization_id, ticket_id, agent_user_id, agent_owner_user_id, plan_id,
       workflow_version_id, sent_by_user_id, waiting_for_ticket_id, created_at, updated_at
FROM kaya.agent_runs;

CREATE VIEW kazan.ticket_agent_pull_requests AS
SELECT id, repository_full_name, number, url, head_branch, head_sha, author_login, state, ci_state,
       ci_rounds_used, fix_runs_used, last_counting_event_at, fix_pending, pending_review_comments,
       head_pushed_at, held_run_kind, held_paths, organization_id, ticket_id, plan_id, agent_run_id,
       pending_sent_by_user_id, created_at, updated_at
FROM kaya.agent_pull_requests;
