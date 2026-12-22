-- Oba Database Schema - Shrine: Add Chat App Grant Enum Value
-- V1_2_266__Shrine_Add_Chat_App_Grant_Enum_Value.sql
--
-- Adds CHAT to shrine_app_grant_app_enum. Chat is the app that holds channels, direct messages,
-- spaces and voice channels, which Kazan held before.
--
-- Alone in its file: a new enum value cannot be used in the transaction that adds it, and
-- V1_2_267 inserts grants of CHAT.

ALTER TYPE shrine_app_grant_app_enum ADD VALUE IF NOT EXISTS 'CHAT';
