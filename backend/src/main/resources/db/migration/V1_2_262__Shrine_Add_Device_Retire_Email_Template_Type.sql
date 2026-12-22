-- Oba Database Schema - Shrine: Add Device Retire Email Template Type
-- V1_2_262__Shrine_Add_Device_Retire_Email_Template_Type.sql
--
-- An OWNER's retirement of a Mac emails every OWNER of the organization, like
-- a lock or an erase, because a retirement cannot be cancelled and the email
-- is the other OWNERs' only warning that a stolen session took a Mac out of
-- management. The email goes through the ULAK_DEVICE_OWNER_EMAIL outbox event
-- and needs its own email template type, added here.

-- =====================================================
-- 1. Alter types
-- =====================================================

ALTER TYPE shrine_notification_email_template_type_enum ADD VALUE IF NOT EXISTS 'DEVICE_RETIRE_REQUESTED';
