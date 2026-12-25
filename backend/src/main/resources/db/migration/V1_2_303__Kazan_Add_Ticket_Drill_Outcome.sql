-- Oba Database Schema - Kazan: Add Ticket Drill Outcome
-- V1_2_303__Kazan_Add_Ticket_Drill_Outcome.sql
--
-- What a drill rehearses (scenario), when it counts as passed (success criteria) and how it ended
-- (outcome). All three are optional on every drill type: the application requires the outcome
-- only when a drill ticket is set to DONE, so drills closed before this column existed stay valid.
--
-- Check constraints on kazan.tickets:
--   tickets_drill_outcome_fields_ck: only a DRILL ticket has a scenario, success criteria or an
--     outcome.
--   tickets_drill_scenario_ck and tickets_drill_success_criteria_ck: a set value is not blank.
--
-- The columns are read with their ticket and never filtered on: no index.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_ticket_drill_outcome_enum AS ENUM ('PASSED', 'PARTIALLY_PASSED', 'FAILED');

-- =====================================================
-- 2. Add columns
-- =====================================================

ALTER TABLE kazan.tickets
    -- The situation the drill rehearses.
    ADD COLUMN drill_scenario VARCHAR(5000) NULL,
    -- What must be true for the drill to count as passed.
    ADD COLUMN drill_success_criteria VARCHAR(5000) NULL,
    -- How the drill ended; null until it is judged.
    ADD COLUMN drill_outcome kazan_ticket_drill_outcome_enum NULL,
    ADD CONSTRAINT tickets_drill_outcome_fields_ck CHECK (type = 'DRILL' OR (drill_scenario IS NULL AND drill_success_criteria IS NULL AND drill_outcome IS NULL)),
    ADD CONSTRAINT tickets_drill_scenario_ck CHECK (drill_scenario IS NULL OR btrim(drill_scenario) <> ''),
    ADD CONSTRAINT tickets_drill_success_criteria_ck CHECK (drill_success_criteria IS NULL OR btrim(drill_success_criteria) <> '');
