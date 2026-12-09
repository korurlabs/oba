-- Oba Database Schema - Kazan: Add Playbook Enum Values
-- V1_2_197__Kazan_Add_Playbook_Enum_Values.sql
--
-- Adds the enum values that playbooks write:
--
--   shrine_key_sequence_kind_enum PLAYBOOK: the KPBK key of a playbook.
--   kazan_ticket_drill_type_enum RESPONSE_EXERCISE: a drill that exercises a playbook ("can we
--     coordinate the response to this scenario?"). It sorts after CHAOS_EXPERIMENT; the order of
--     the labels carries no meaning.
--
-- Alone in their file: a new enum value cannot be used in the transaction that adds it, and
-- V1_2_198 uses both in check constraints.

ALTER TYPE shrine_key_sequence_kind_enum ADD VALUE IF NOT EXISTS 'PLAYBOOK';
ALTER TYPE kazan_ticket_drill_type_enum ADD VALUE IF NOT EXISTS 'RESPONSE_EXERCISE';
