-- Oba Database Schema - Kaya: Add AGENT_RUN_STARTED To User Audit Action Enum
-- V1_2_156__Kaya_Add_Agent_Run_Started_To_User_Audit_Action_Enum.sql
--
-- Extends identity_user_audit_entry_action_enum with AGENT_RUN_STARTED, the entry
-- written on an agent's user each time a session starts one of its Kazan agent runs,
-- with the run and the session URL, so a start with a leaked agent token can be traced.
-- Alone in its file: a new enum value cannot be used in the transaction that adds it.

ALTER TYPE identity_user_audit_entry_action_enum ADD VALUE IF NOT EXISTS 'AGENT_RUN_STARTED';
