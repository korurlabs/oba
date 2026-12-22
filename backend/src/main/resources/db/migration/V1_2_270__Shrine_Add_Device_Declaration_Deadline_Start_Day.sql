-- Oba Database Schema - Shrine: Add Device Declaration Deadline Start Day
-- V1_2_270__Shrine_Add_Device_Declaration_Deadline_Start_Day.sql
--
-- The macOS update enforcement tells each Mac to install a target version by a
-- deadline: the organization's update deadline days counted from the day the
-- target version was first saved. A change of only the deadline days must move
-- the deadline, so that day is kept beside the declaration. It stays out of the
-- payload, which every Mac receives as it is stored.
--
-- deadline_start_day is null for every other declaration.

-- =====================================================
-- 1. Alter tables
-- =====================================================

ALTER TABLE shrine.device_declarations
    ADD COLUMN deadline_start_day DATE NULL;
