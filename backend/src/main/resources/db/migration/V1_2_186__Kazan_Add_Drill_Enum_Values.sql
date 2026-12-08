-- Oba Database Schema - Kazan: Add Drill Enum Values
-- V1_2_176__Kazan_Add_Drill_Enum_Values.sql
--
-- Adds the enum values that disaster drills write:
--
--   kazan_ticket_type_enum DRILL: a ticket that is one run of a compliance drill.
--   kaya_agent_run_kind_enum DRILL: an agent run that executes a drill ticket.
--
-- Alone in their file: a new enum value cannot be used in the transaction that
-- adds it, and V1_2_177 uses the ticket type value in a check constraint.

ALTER TYPE kazan_ticket_type_enum ADD VALUE IF NOT EXISTS 'DRILL';
ALTER TYPE kaya_agent_run_kind_enum ADD VALUE IF NOT EXISTS 'DRILL';
