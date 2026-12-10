-- Oba Database Schema - Kaya: Add Agent Run Fired Session Id
-- V1_2_203__Kaya_Add_Agent_Run_Fired_Session_Id.sql
--
-- A fire of an agent's routine starts one hosted session for a run, and only that session may start the
-- run. Every session of an agent calls Kaya with the same machine token, so the run keeps the id of the
-- session its fire started, as the routine API answered it. A start from any other session is refused
-- while oba.kaya.agent-runs.require-run-session is on, and only logged while it is off.
--
-- Changes:
--   agent_runs.fired_session_id  new, the id of the session the last fire started (null when no fire
--                                answered with one, such as a run fired before this change, whose start
--                                is refused or logged in the same way).

-- =====================================================
-- 1. Agent run fired session
-- =====================================================

ALTER TABLE kaya.agent_runs ADD COLUMN fired_session_id VARCHAR(200);
