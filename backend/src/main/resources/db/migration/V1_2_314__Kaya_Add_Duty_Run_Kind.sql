-- Oba Database Schema - Kaya: Add Duty Run Kind
-- V1_2_314__Kaya_Add_Duty_Run_Kind.sql
--
-- Adds the value of kaya_agent_run_kind_enum for a run that serves a standing duty:
--
--   DUTY: an agent run that belongs to a duty.
--
-- PostgreSQL cannot use a new enum value in the transaction that adds it, so this file only adds the value and
-- the checks that name it are created by a later migration.

ALTER TYPE kaya_agent_run_kind_enum ADD VALUE IF NOT EXISTS 'DUTY';
