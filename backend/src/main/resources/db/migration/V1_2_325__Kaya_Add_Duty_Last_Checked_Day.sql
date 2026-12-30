-- Oba Database Schema - Kaya: Add Duty Last Checked Day
-- V1_2_325__Kaya_Add_Duty_Last_Checked_Day.sql
--
-- last_checked_day is the latest calendar day in UTC on which the server checked
-- a duty for a day without a run. It is null for a duty that was never checked.
--
-- The column has no default and no check constraint, and there is no backfill,
-- because no existing duty has been checked.
--
-- No query looks a duty up by the column alone, so there is no index.

-- =====================================================
-- 1. Add the last checked day of a duty
-- =====================================================

ALTER TABLE kaya.duties
    ADD COLUMN last_checked_day DATE;
