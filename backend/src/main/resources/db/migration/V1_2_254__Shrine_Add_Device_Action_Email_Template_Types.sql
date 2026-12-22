-- Oba Database Schema - Shrine: Add Device Action Email Template Types
-- V1_2_254__Shrine_Add_Device_Action_Email_Template_Types.sql
--
-- An OWNER's lock or erase of a Mac emails every OWNER of the organization,
-- because there is no cancel and the email is the other OWNERs' only warning
-- that a stolen session queued a lock or a wipe. The emails go through the
-- ULAK_DEVICE_OWNER_EMAIL outbox event added by V1_2_230 and need their own
-- email template types, added here.

-- =====================================================
-- 1. Alter types
-- =====================================================

ALTER TYPE shrine_notification_email_template_type_enum ADD VALUE IF NOT EXISTS 'DEVICE_LOCK_REQUESTED';
ALTER TYPE shrine_notification_email_template_type_enum ADD VALUE IF NOT EXISTS 'DEVICE_ERASE_REQUESTED';
