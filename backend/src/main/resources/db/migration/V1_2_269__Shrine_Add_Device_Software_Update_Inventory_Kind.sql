-- Oba Database Schema - Shrine: Add Device Software Update Inventory Kind
-- V1_2_269__Shrine_Add_Device_Software_Update_Inventory_Kind.sql
--
-- Each Mac reports, through its declarative management status report, how far
-- it got with the macOS update its organization enforces: the update's install
-- state, the version waiting to install and the version it runs.
--
-- shrine_device_inventory_kind_enum SOFTWARE_UPDATE names the inventory row
-- that keeps the latest of these values, by their status path, such as
-- softwareupdate.install-state. A Mac reports only what changed, so each report
-- updates the values it names and keeps the others.
--
-- Alone in its file: a new enum value cannot be used in the transaction that
-- adds it.

-- =====================================================
-- 1. Alter types
-- =====================================================

ALTER TYPE shrine_device_inventory_kind_enum ADD VALUE IF NOT EXISTS 'SOFTWARE_UPDATE';
