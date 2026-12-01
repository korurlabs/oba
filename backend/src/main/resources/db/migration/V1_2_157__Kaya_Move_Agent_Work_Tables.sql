-- Oba Database Schema - Kaya Move Agent Work Tables
-- V1_2_157__Kaya_Move_Agent_Work_Tables.sql
--
-- The work an agent does on a ticket belongs to Kaya, which manages agents,
-- while Kazan keeps the tickets, pull requests and chat the work refers to.
-- This puts the four agent work tables in schema kaya under names without
-- the ticket_ prefix:
--
--   kazan.agent_workflow_versions     -> kaya.agent_workflow_versions
--   kazan.ticket_agent_runs           -> kaya.agent_runs
--   kazan.ticket_agent_plans          -> kaya.agent_plans
--   kazan.ticket_agent_pull_requests  -> kaya.agent_pull_requests
--
-- and renames their constraints, indexes and enum types to match. Columns,
-- values, keys and delete rules stay as they are, so every row keeps its
-- meaning.
--
-- ALTER TABLE ... SET SCHEMA moves a table with its rows, constraints and
-- indexes, and every foreign key that points at it follows, so no row is
-- copied. Renaming a primary key or unique constraint renames its index too;
-- the partial unique and plain indexes are renamed with ALTER INDEX. The enum
-- types live outside both schemas and are only renamed.

-- =====================================================
-- 1. Move tables
-- =====================================================

ALTER TABLE kazan.agent_workflow_versions     SET SCHEMA kaya;
ALTER TABLE kazan.ticket_agent_runs           SET SCHEMA kaya;
ALTER TABLE kazan.ticket_agent_plans          SET SCHEMA kaya;
ALTER TABLE kazan.ticket_agent_pull_requests  SET SCHEMA kaya;

-- =====================================================
-- 2. Rename tables
-- =====================================================

ALTER TABLE kaya.ticket_agent_runs           RENAME TO agent_runs;
ALTER TABLE kaya.ticket_agent_plans          RENAME TO agent_plans;
ALTER TABLE kaya.ticket_agent_pull_requests  RENAME TO agent_pull_requests;

-- =====================================================
-- 3. Rename enum types
-- =====================================================

ALTER TYPE kazan_ticket_agent_run_kind_enum               RENAME TO kaya_agent_run_kind_enum;
ALTER TYPE kazan_ticket_agent_run_state_enum              RENAME TO kaya_agent_run_state_enum;
ALTER TYPE kazan_ticket_agent_plan_state_enum             RENAME TO kaya_agent_plan_state_enum;
ALTER TYPE kazan_ticket_agent_pull_request_state_enum     RENAME TO kaya_agent_pull_request_state_enum;
ALTER TYPE kazan_ticket_agent_pull_request_ci_state_enum  RENAME TO kaya_agent_pull_request_ci_state_enum;

-- =====================================================
-- 4. Rename constraints
-- =====================================================

ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_pk TO agent_runs_pk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_fire_count_ck TO agent_runs_fire_count_ck;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_organization_id_fk TO agent_runs_organization_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_ticket_id_fk TO agent_runs_ticket_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_agent_user_id_fk TO agent_runs_agent_user_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_agent_owner_user_id_fk TO agent_runs_agent_owner_user_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_workflow_version_id_fk TO agent_runs_workflow_version_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_sent_by_user_id_fk TO agent_runs_sent_by_user_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_waiting_for_ticket_id_fk TO agent_runs_waiting_for_ticket_id_fk;
ALTER TABLE kaya.agent_runs RENAME CONSTRAINT ticket_agent_runs_plan_id_fk TO agent_runs_plan_id_fk;

ALTER TABLE kaya.agent_plans RENAME CONSTRAINT ticket_agent_plans_pk TO agent_plans_pk;
ALTER TABLE kaya.agent_plans RENAME CONSTRAINT ticket_agent_plans_ticket_id_version_number_uk TO agent_plans_ticket_id_version_number_uk;
ALTER TABLE kaya.agent_plans RENAME CONSTRAINT ticket_agent_plans_version_number_ck TO agent_plans_version_number_ck;
ALTER TABLE kaya.agent_plans RENAME CONSTRAINT ticket_agent_plans_organization_id_fk TO agent_plans_organization_id_fk;
ALTER TABLE kaya.agent_plans RENAME CONSTRAINT ticket_agent_plans_ticket_id_fk TO agent_plans_ticket_id_fk;
ALTER TABLE kaya.agent_plans RENAME CONSTRAINT ticket_agent_plans_agent_user_id_fk TO agent_plans_agent_user_id_fk;
ALTER TABLE kaya.agent_plans RENAME CONSTRAINT ticket_agent_plans_run_id_fk TO agent_plans_run_id_fk;
ALTER TABLE kaya.agent_plans RENAME CONSTRAINT ticket_agent_plans_decided_by_user_id_fk TO agent_plans_decided_by_user_id_fk;

ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_pk TO agent_pull_requests_pk;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_ci_rounds_used_ck TO agent_pull_requests_ci_rounds_used_ck;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_fix_runs_used_ck TO agent_pull_requests_fix_runs_used_ck;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_organization_id_fk TO agent_pull_requests_organization_id_fk;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_ticket_id_fk TO agent_pull_requests_ticket_id_fk;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_plan_id_fk TO agent_pull_requests_plan_id_fk;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_agent_run_id_fk TO agent_pull_requests_agent_run_id_fk;
ALTER TABLE kaya.agent_pull_requests RENAME CONSTRAINT ticket_agent_pull_requests_pending_sent_by_user_id_fk TO agent_pull_requests_pending_sent_by_user_id_fk;

-- =====================================================
-- 5. Rename indexes
-- =====================================================

ALTER INDEX kaya.ticket_agent_runs_ticket_id_active_uk RENAME TO agent_runs_ticket_id_active_uk;
ALTER INDEX kaya.ticket_agent_runs_agent_user_id_state_idx RENAME TO agent_runs_agent_user_id_state_idx;
ALTER INDEX kaya.ticket_agent_runs_ticket_id_kind_created_at_idx RENAME TO agent_runs_ticket_id_kind_created_at_idx;
ALTER INDEX kaya.ticket_agent_runs_organization_id_idx RENAME TO agent_runs_organization_id_idx;
ALTER INDEX kaya.ticket_agent_runs_agent_owner_user_id_idx RENAME TO agent_runs_agent_owner_user_id_idx;
ALTER INDEX kaya.ticket_agent_runs_plan_id_idx RENAME TO agent_runs_plan_id_idx;
ALTER INDEX kaya.ticket_agent_runs_workflow_version_id_idx RENAME TO agent_runs_workflow_version_id_idx;
ALTER INDEX kaya.ticket_agent_runs_sent_by_user_id_idx RENAME TO agent_runs_sent_by_user_id_idx;
ALTER INDEX kaya.ticket_agent_runs_waiting_for_ticket_id_idx RENAME TO agent_runs_waiting_for_ticket_id_idx;

ALTER INDEX kaya.ticket_agent_plans_ticket_id_approved_uk RENAME TO agent_plans_ticket_id_approved_uk;
ALTER INDEX kaya.ticket_agent_plans_organization_id_idx RENAME TO agent_plans_organization_id_idx;
ALTER INDEX kaya.ticket_agent_plans_agent_user_id_idx RENAME TO agent_plans_agent_user_id_idx;
ALTER INDEX kaya.ticket_agent_plans_run_id_idx RENAME TO agent_plans_run_id_idx;
ALTER INDEX kaya.ticket_agent_plans_decided_by_user_id_idx RENAME TO agent_plans_decided_by_user_id_idx;

ALTER INDEX kaya.ticket_agent_pull_requests_repository_full_name_number_uk RENAME TO agent_pull_requests_repository_full_name_number_uk;
ALTER INDEX kaya.ticket_agent_pull_requests_ticket_id_open_uk RENAME TO agent_pull_requests_ticket_id_open_uk;
ALTER INDEX kaya.ticket_agent_pull_requests_ticket_id_idx RENAME TO agent_pull_requests_ticket_id_idx;
ALTER INDEX kaya.ticket_agent_pull_requests_agent_run_id_idx RENAME TO agent_pull_requests_agent_run_id_idx;
ALTER INDEX kaya.ticket_agent_pull_requests_organization_id_idx RENAME TO agent_pull_requests_organization_id_idx;
ALTER INDEX kaya.ticket_agent_pull_requests_plan_id_idx RENAME TO agent_pull_requests_plan_id_idx;
ALTER INDEX kaya.ticket_agent_pull_requests_pending_sent_by_user_id_idx RENAME TO agent_pull_requests_pending_sent_by_user_id_idx;
