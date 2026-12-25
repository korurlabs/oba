-- Oba Database Schema - Shrine: Add Mail Account Outbox Values
-- V1_2_311__Shrine_Add_Mail_Account_Outbox_Values.sql
--
-- Adds the outbox values that keep mail accounts in line with memberships:
--
--   shrine_outbox_event_type_enum MAIL_ACCOUNT_SYNC: one member whose mail account is created, blocked or opened
--     according to the membership at the time the event is handled.
--   shrine_outbox_target_system_enum STALWART: the mail server.
--
-- The dead event table shares both enums, so a change that keeps failing is kept there too.

ALTER TYPE shrine_outbox_event_type_enum ADD VALUE IF NOT EXISTS 'MAIL_ACCOUNT_SYNC';
ALTER TYPE shrine_outbox_target_system_enum ADD VALUE IF NOT EXISTS 'STALWART';
