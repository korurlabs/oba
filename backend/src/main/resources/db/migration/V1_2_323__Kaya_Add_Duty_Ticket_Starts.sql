-- Oba Database Schema - Kaya: Add Duty Ticket Starts
-- V1_2_323__Kaya_Add_Duty_Ticket_Starts.sql
--
-- A standing duty may start the plan run of a ticket, up to a number of ticket
-- starts per week that the duty carries. A run started this way records the duty
-- that started it, so the starts of a duty can be counted.
--
-- max_ticket_starts_per_week is 0 to 20. The default of 0 gives every existing
-- duty no ticket starts, and lets an insert that does not name the column still
-- succeed while the previous release runs.
--
-- started_by_duty_id is not duty_id: duty_id is the duty a DUTY run works for,
-- while started_by_duty_id is set only on a PLAN run of a ticket. The view
-- kazan.ticket_agent_runs keeps its columns.
--
-- Delete rules:
--   agent_runs_started_by_duty_id_fk has no delete rule: a duty itself is never
--     deleted, because its runs refer to it. Deleting an organization deletes its
--     duties and its runs together.
--
-- Indexes:
--   agent_runs_started_by_duty_id_created_at_idx serves the starts of a duty by
--     age and the foreign key. It holds only the runs that a duty started.

-- =====================================================
-- 1. Add the ticket start limit of a duty
-- =====================================================

ALTER TABLE kaya.duties
    ADD COLUMN max_ticket_starts_per_week INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT duties_max_ticket_starts_per_week_ck CHECK ((max_ticket_starts_per_week BETWEEN 0 AND 20));

-- =====================================================
-- 2. Add the duty that started an agent run
-- =====================================================

ALTER TABLE kaya.agent_runs
    ADD COLUMN started_by_duty_id UUID,
    ADD CONSTRAINT agent_runs_started_by_duty_id_fk FOREIGN KEY (started_by_duty_id) REFERENCES kaya.duties(id),
    ADD CONSTRAINT agent_runs_started_by_duty_id_plan_ticket_ck
        CHECK ((started_by_duty_id IS NULL OR (kind = 'PLAN' AND ticket_id IS NOT NULL)));

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX agent_runs_started_by_duty_id_created_at_idx ON kaya.agent_runs USING btree (started_by_duty_id, created_at) WHERE (started_by_duty_id IS NOT NULL);
