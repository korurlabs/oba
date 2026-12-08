-- Oba Database Schema - Kazan: Add Drill Enum Values
-- V1_2_176__Kazan_Add_Drill_Enum_Values.sql
--
-- Adds the enum values that disaster drills write:
--
--   kazan_compliance_evidence_type_enum DRILL_RUN: evidence whose source is a
--       completed drill run.
--   kaya_agent_run_kind_enum DRILL: an agent run that executes one drill run.
--
-- Alone in their file: a new enum value cannot be used in the transaction that
-- adds it, and V1_2_177 uses both values in check constraints.

ALTER TYPE kazan_compliance_evidence_type_enum ADD VALUE IF NOT EXISTS 'DRILL_RUN';
ALTER TYPE kaya_agent_run_kind_enum ADD VALUE IF NOT EXISTS 'DRILL';
