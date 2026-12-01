-- Oba Database Schema - Kaya: Serve Agent Workflows From Packs
-- V1_2_163__Kaya_Serve_Agent_Workflows_From_Packs.sql
--
-- An agent run follows the workflow its organization's packs deliver at
-- .agents/workflows/agent-run-plan.md, agent-run-build.md or agent-run-fix.md,
-- read from the current version of a required pack, so a workflow is changed,
-- reviewed and approved like every other pack file. The separately published
-- texts in kaya.agent_workflow_versions are dropped.
--
-- kaya.agent_runs.workflow_id names the kaya.workflows row a run was served
-- when it started; its brief keeps serving that text after a newer pack
-- version is approved. It replaces workflow_version_id, which named a row of
-- the dropped table, so a run started before this migration names none.
--
-- Delete rules:
--   agent_runs.workflow_id has no delete rule: a workflow a run followed
--       belongs to an approved pack version, which is never deleted.
--
-- Indexes:
--   agent_runs_workflow_id_idx  foreign key, on the runs that started.

-- =====================================================
-- 1. Drop the published workflow texts
-- =====================================================

ALTER TABLE kaya.agent_runs DROP CONSTRAINT agent_runs_workflow_version_id_fk;
DROP INDEX kaya.agent_runs_workflow_version_id_idx;
ALTER TABLE kaya.agent_runs DROP COLUMN workflow_version_id;

DROP TABLE kaya.agent_workflow_versions;

-- =====================================================
-- 2. Name the served pack workflow
-- =====================================================

ALTER TABLE kaya.agent_runs
    ADD COLUMN workflow_id UUID,
    ADD CONSTRAINT agent_runs_workflow_id_fk FOREIGN KEY (workflow_id) REFERENCES kaya.workflows(id);

CREATE INDEX agent_runs_workflow_id_idx ON kaya.agent_runs USING btree (workflow_id) WHERE workflow_id IS NOT NULL;
