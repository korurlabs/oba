-- Oba Database Schema - Shrine: Add Device Baseline Changed Email Template Type
-- V1_2_281__Shrine_Add_Device_Baseline_Changed_Email_Template_Type.sql
--
-- A change of an organization's device baseline sets the security settings
-- its managed Macs must meet, so every OWNER of the organization is emailed
-- about it, also when a stolen session made the change. The email goes through the ULAK_DEVICE_OWNER_EMAIL
-- outbox event added by V1_2_230 and needs its own email template type, added
-- here.

-- =====================================================
-- 1. Alter types
-- =====================================================

ALTER TYPE shrine_notification_email_template_type_enum ADD VALUE IF NOT EXISTS 'DEVICE_BASELINE_CHANGED';
