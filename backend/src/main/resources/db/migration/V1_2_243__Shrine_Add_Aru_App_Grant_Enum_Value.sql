-- Oba Database Schema - Shrine: Add Aru App Grant Enum Value
-- V1_2_243__Shrine_Add_Aru_App_Grant_Enum_Value.sql
--
-- Adds ARU to shrine_app_grant_app_enum. Aru is the app that holds documents, document folders and
-- document templates, which Otak held before.
--
-- Alone in its file: a new enum value cannot be used in the transaction that adds it, and
-- V1_2_244 inserts grants of ARU.

ALTER TYPE shrine_app_grant_app_enum ADD VALUE IF NOT EXISTS 'ARU';
