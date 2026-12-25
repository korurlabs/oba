-- Oba Database Schema - Shrine: Add Mail App Enum Values
-- V1_2_308__Shrine_Add_Mail_App_Enum_Values.sql
--
-- Adds MAIL to the two types that list every app. Grants nothing: in an existing organization
-- only an owner opens Mail until an admin grants it.

ALTER TYPE shrine_app_grant_app_enum ADD VALUE IF NOT EXISTS 'MAIL';
ALTER TYPE shrine_inbox_notification_app_enum ADD VALUE IF NOT EXISTS 'MAIL';
