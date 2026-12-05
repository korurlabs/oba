-- Oba Database Schema - Kazan: Add OBA To System Actor Type Enum
-- V1_2_148__Kazan_Add_Oba_System_Actor_Type.sql
--
-- Extends kazan_system_actor_type_enum with OBA, the system actor oba itself
-- reports incidents as when one of its own checks finds something wrong, so such
-- a ticket does not claim that Alertmanager raised it.
-- Alone in its file: a new enum value cannot be used in the transaction that adds it.

ALTER TYPE kazan_system_actor_type_enum ADD VALUE IF NOT EXISTS 'OBA';
