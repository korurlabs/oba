-- Oba Database Schema - Kazan Add Agent Run Classified Head
-- V1_2_159__Kazan_Add_Agent_Run_Classified_Head.sql
--
-- kazan.ticket_agent_runs.classified_head_sha holds, for a FIX or CI_FIX
-- run, the head commit of its pull request whose changed files Kazan read
-- for agent configuration: the head Kazan had recorded when it queued or
-- released the run. Right before the fire Kazan reads the pull request's
-- head on GitHub; when it differs, Kazan reads the changed files again and
-- either records the new head here or, when they change agent
-- configuration or cannot be read, holds the run instead of firing it. The
-- run's brief serves this head, so the session checks out that commit and
-- not a later push to the branch.
--
-- The column is NULL on every existing row, on PLAN and BUILD runs, and on
-- a fix run queued before its pull request reported a head; the check
-- before the fire then reads the files of the head GitHub names.

-- =====================================================
-- 1. Add columns
-- =====================================================

ALTER TABLE kazan.ticket_agent_runs
    ADD COLUMN classified_head_sha CHAR(40);
