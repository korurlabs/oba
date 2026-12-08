-- Oba Database Schema - Kazan: Add Drill Enum Values
-- V1_2_186__Kazan_Add_Drill_Enum_Values.sql
--
-- Adds the enum values that disaster drills write:
--
--   kazan_ticket_type_enum DRILL: a ticket that is one run of a drill. A drill is an
--     ordinary ticket; its fields are columns of kazan.tickets.
--   shrine_key_sequence_kind_enum PLAYBOOK: the KPBK key of a playbook. A drill has no
--     key sequence kind, it carries the board's ticket key.
--
-- An agent run has no drill kind: a drill ticket runs the standard plan and build runs.
--
-- Alone in their file: a new enum value cannot be used in the transaction that
-- adds it, and V1_2_187 uses the ticket type value in check constraints.

ALTER TYPE kazan_ticket_type_enum ADD VALUE IF NOT EXISTS 'DRILL';
ALTER TYPE shrine_key_sequence_kind_enum ADD VALUE IF NOT EXISTS 'PLAYBOOK';
