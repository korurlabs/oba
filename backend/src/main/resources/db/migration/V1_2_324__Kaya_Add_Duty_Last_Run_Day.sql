-- Oba Database Schema - Kaya: Add Duty Last Run Day
-- V1_2_324__Kaya_Add_Duty_Last_Run_Day.sql
--
-- last_run_day is the calendar day in UTC whose daily start of a duty is
-- settled. It is null until a day is settled.
--
-- The column has no default and no check constraint, and there is no backfill,
-- because no day of an existing duty has been settled.
--
-- No query looks a duty up by the column alone, so there is no index.

-- =====================================================
-- 1. Add the last settled day of a duty
-- =====================================================

ALTER TABLE kaya.duties
    ADD COLUMN last_run_day DATE;
