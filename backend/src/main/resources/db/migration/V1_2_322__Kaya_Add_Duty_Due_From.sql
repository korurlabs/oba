-- Oba Database Schema - Kaya: Add Duty Due From
-- V1_2_322__Kaya_Add_Duty_Due_From.sql
--
-- due_from is the calendar day in UTC from which a duty is due, so the days a
-- duty was stopped are not caught up.
--
-- It is null for a duty without a recorded start: one that was never started, or
-- one that was started before this column existed and is not ACTIVE now. An
-- ACTIVE duty that exists now counts as due from the day of this migration.
-- The column has no default and no check constraint, so a row without a day,
-- ACTIVE ones included, can still be stored.
--
-- No query filters or sorts on the column, so there is no index.
--
-- The backfill leaves version and updated_at as they are: it is no change that
-- a person made to the duty.

-- =====================================================
-- 1. Add the first due day of a duty
-- =====================================================

ALTER TABLE kaya.duties
    ADD COLUMN due_from DATE;

-- =====================================================
-- 2. Set the day of the active duties
-- =====================================================

UPDATE kaya.duties
SET due_from = (CURRENT_TIMESTAMP AT TIME ZONE 'UTC')::date
WHERE status = 'ACTIVE';
