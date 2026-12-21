-- Oba Database Schema - Shrine: Add Aru Inbox Notification App Enum Value
-- V1_2_251__Shrine_Add_Aru_Inbox_Notification_App_Enum_Value.sql
--
-- Adds ARU to shrine_inbox_notification_app_enum so it matches the Java App enum, which now lists
-- Aru. It is the only other enum or check constraint that lists the apps.
--
-- Alone in its file: a new enum value cannot be used in the transaction that adds it.

ALTER TYPE shrine_inbox_notification_app_enum ADD VALUE IF NOT EXISTS 'ARU';
