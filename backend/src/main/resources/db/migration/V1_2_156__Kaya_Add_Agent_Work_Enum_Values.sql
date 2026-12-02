-- Oba Database Schema - Kaya Add Agent Work Enum Values
-- V1_2_156__Kaya_Add_Agent_Work_Enum_Values.sql
--
-- Adds the enum values that agent work on tickets writes:
--
--   identity_user_audit_entry_action_enum AGENT_RUN_STARTED: the entry written
--       on an agent's user each time a session starts one of its agent runs,
--       with the run and the session URL, so a start with a leaked machine
--       token can be traced.
--   plan_plan_kind_enum AGENT: the plan of one ticket that its agent runs
--       propose, reviewed in Kaya's plan domain like any other plan.
--   plan_plan_version_source_enum AGENT_RUN: a version a PLAN run submitted
--       through its run.
--   session_session_link_source_enum AGENT_RUN: the source of the ticket link
--       Kaya writes on the session that records an agent run, so the session
--       names the ticket the run works on although neither the recorder nor a
--       member added it.
--
-- Alone in their file: a new enum value cannot be used in the transaction that
-- adds it, and a later migration uses AGENT in a check constraint.

ALTER TYPE identity_user_audit_entry_action_enum ADD VALUE IF NOT EXISTS 'AGENT_RUN_STARTED';
ALTER TYPE plan_plan_kind_enum ADD VALUE IF NOT EXISTS 'AGENT';
ALTER TYPE plan_plan_version_source_enum ADD VALUE IF NOT EXISTS 'AGENT_RUN';
ALTER TYPE session_session_link_source_enum ADD VALUE IF NOT EXISTS 'AGENT_RUN';
