-- Oba Database Schema - Shrine: Add EVIDENCE To Storage Entity Type Enum
-- V1_2_171__Shrine_Add_Evidence_To_Storage_Entity_Type_Enum.sql
--
-- Extends shrine_storage_entity_type_enum with EVIDENCE so that shrine.attachments
-- can hold the files of Kazan compliance evidence of type FILE.
-- Alone in its file: a new enum value cannot be used in the transaction that adds it.

ALTER TYPE shrine_storage_entity_type_enum ADD VALUE IF NOT EXISTS 'EVIDENCE';
