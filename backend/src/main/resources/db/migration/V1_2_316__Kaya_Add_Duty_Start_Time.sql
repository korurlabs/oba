-- Oba Database Schema - Kaya: Add Duty Start Time
-- V1_2_316__Kaya_Add_Duty_Start_Time.sql
--
-- A duty is due once a day at its start time, a time of day in UTC, the zone of
-- the scheduled jobs.
--
-- start_time has no default, so no insert can forget the time. Nothing can create
-- a duty before this column exists. A row put in by hand makes this migration
-- fail and change nothing.
--
-- version is the optimistic lock of a duty: every write of the application raises
-- it, so a change based on an older copy can be refused.
--
-- Neither column is a foreign key or narrows a query, so there is no index.

-- =====================================================
-- 1. Add the start time and the version of a duty
-- =====================================================

ALTER TABLE kaya.duties
    ADD COLUMN start_time TIME NOT NULL,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
