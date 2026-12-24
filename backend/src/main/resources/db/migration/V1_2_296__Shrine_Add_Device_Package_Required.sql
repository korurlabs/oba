-- Oba Database Schema - Shrine: Add Device Package Required
-- V1_2_296__Shrine_Add_Device_Package_Required.sql
--
-- required tells whether the organization's Macs must have the app the package
-- installs. An OWNER stops requiring an app by clearing the flag: the row stays,
-- so the Macs' install rows and the audit trail keep pointing at it, and the app
-- stays on the Macs that have it. Registering the app again sets the flag.
--
-- Every package registered before was registered to reach every Mac, so existing
-- rows are required.

-- =====================================================
-- 1. Add columns
-- =====================================================

ALTER TABLE shrine.device_packages
    ADD COLUMN required BOOLEAN NOT NULL DEFAULT true;
