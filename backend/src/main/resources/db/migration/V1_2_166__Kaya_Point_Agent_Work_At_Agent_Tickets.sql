-- Oba Database Schema - Kaya Point Agent Work At Agent Tickets
-- V1_2_166__Kaya_Point_Agent_Work_At_Agent_Tickets.sql
--
-- Agent work in schema kaya refers to a ticket through kaya.agent_tickets,
-- Kaya's own copy of the tickets an agent works on, instead of through
-- kazan.tickets, so no table of Kaya depends on the ticket app's schema.
--
-- Before the foreign keys move, every ticket that a Kaya row refers to and
-- that the copy lacks (for example a run on a ticket whose agent was
-- unassigned before the copy existed) is copied from kazan.tickets, with the
-- same columns and stage mapping as the copy's first backfill and deleted_at
-- set from the ticket's deleted flag. Such a ticket gets no assignee rows:
-- no agent is assigned to it.
--
-- Foreign keys moved to kaya.agent_tickets(ticket_id), each with the delete
-- rule it had on kazan.tickets:
--   agent_runs.ticket_id             ON DELETE SET NULL: a run outlives the
--                    copy of its ticket and only loses the link.
--   agent_pull_requests.ticket_id    no rule: a copy with a pull request
--                    cannot be deleted.
--   plans.ticket_id                  no rule, as above.
--   agent_plan_versions.ticket_id    no rule, as above.
-- Copies are deleted only with their organization, whose own cascade deletes
-- the rows that refer to them in the same statement.
--
-- agent_runs.waiting_for_ticket_id loses its foreign key and gets none: the
-- ticket a run waits for may have no agent and so no copy, and Kaya never
-- joins on it. Its index stays.
--
-- Indexes: the target is the primary key of agent_tickets; the referring
-- columns keep the indexes they already have (the foreign keys' own columns
-- lead the unique indexes agent_runs_ticket_id_active_uk,
-- agent_pull_requests_ticket_id_idx, plans_ticket_id_uk and
-- agent_plan_versions_ticket_id_version_number_uk).

-- =====================================================
-- 1. Copy the tickets the copy lacks
-- =====================================================

INSERT INTO kaya.agent_tickets
    (ticket_id, ticket_key, title, description, stage, deleted_at, organization_id, board_id, created_at, updated_at)
SELECT t.id, t.key, t.title, t.description, t.status::text::kaya_agent_ticket_stage_enum,
       CASE WHEN t.deleted THEN t.updated_at END, b.organization_id, t.board_id, now(), now()
FROM kazan.tickets t
JOIN kazan.boards b ON b.id = t.board_id
WHERE (t.id IN (SELECT ticket_id FROM kaya.agent_runs WHERE ticket_id IS NOT NULL)
       OR t.id IN (SELECT ticket_id FROM kaya.agent_pull_requests WHERE ticket_id IS NOT NULL)
       OR t.id IN (SELECT ticket_id FROM kaya.plans WHERE ticket_id IS NOT NULL)
       OR t.id IN (SELECT ticket_id FROM kaya.agent_plan_versions))
  AND NOT EXISTS (SELECT 1 FROM kaya.agent_tickets c WHERE c.ticket_id = t.id);

-- =====================================================
-- 2. Move the foreign keys
-- =====================================================

ALTER TABLE kaya.agent_runs DROP CONSTRAINT agent_runs_ticket_id_fk;
ALTER TABLE kaya.agent_runs DROP CONSTRAINT agent_runs_waiting_for_ticket_id_fk;
ALTER TABLE kaya.agent_runs
    ADD CONSTRAINT agent_runs_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kaya.agent_tickets(ticket_id) ON DELETE SET NULL;

ALTER TABLE kaya.agent_pull_requests DROP CONSTRAINT agent_pull_requests_ticket_id_fk;
ALTER TABLE kaya.agent_pull_requests
    ADD CONSTRAINT agent_pull_requests_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kaya.agent_tickets(ticket_id);

ALTER TABLE kaya.plans DROP CONSTRAINT plans_ticket_id_fk;
ALTER TABLE kaya.plans
    ADD CONSTRAINT plans_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kaya.agent_tickets(ticket_id);

ALTER TABLE kaya.agent_plan_versions DROP CONSTRAINT agent_plan_versions_ticket_id_fk;
ALTER TABLE kaya.agent_plan_versions
    ADD CONSTRAINT agent_plan_versions_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kaya.agent_tickets(ticket_id);
