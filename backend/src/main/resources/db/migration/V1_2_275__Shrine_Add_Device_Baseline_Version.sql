-- Oba Database Schema - Shrine: Add Device Baseline Version
-- V1_2_275__Shrine_Add_Device_Baseline_Version.sql
--
-- An owner replaces the device baseline as a whole, so a change made from an
-- older copy would silently undo another owner's newer change. Each row carries
-- an optimistic locking version that a change must send back. A row starts at
-- 1, because 0 is the version of the defaults an organization without a row
-- follows.

-- =====================================================
-- 1. Alter tables
-- =====================================================

ALTER TABLE shrine.device_baselines
    ADD COLUMN version BIGINT NOT NULL DEFAULT 1;
