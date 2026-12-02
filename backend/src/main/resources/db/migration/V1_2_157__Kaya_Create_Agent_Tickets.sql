-- Oba Database Schema - Kaya Create Agent Tickets
-- V1_2_157__Kaya_Create_Agent_Tickets.sql
--
-- kaya.agent_tickets is Kaya's own copy of every ticket an agent is assigned
-- to or has worked on, and kaya.agent_ticket_assignees holds the agents among
-- its assignees. Agent work reads the ticket's key, text and stage, and
-- whether an agent is still assigned, from these tables instead of Kazan's,
-- and its tables refer to a ticket through this copy, so Kaya never reads the
-- ticket app and no table of Kaya depends on the ticket app's schema.
--
-- Kazan publishes an event inside the transaction of every ticket change that
-- matters to agent work (an agent assigned or removed, a new title,
-- description, status, board or key of a ticket with an agent among its
-- assignees, a move to DONE, a delete); Kaya writes these tables synchronously
-- in the same transaction, so the change never commits without its copy.
--
-- Columns of agent_tickets:
--   ticket_id        Kazan's ID of the ticket; no foreign key, so Kaya does
--                    not depend on Kazan's schema.
--   ticket_key       the ticket's key, "KZN-311"; it changes when the ticket
--                    moves to another board.
--   stage            the ticket's status, under the same names.
--   deleted_at       set when the ticket was deleted; the row is kept, so a
--                    restored ticket's next change finds it again.
--   board_id         the ticket's board; no foreign key, as for ticket_id.
--
-- Delete rules:
--   agent_tickets.organization_id ON DELETE CASCADE: deleting an organization
--                    deletes its copies.
--   agent_ticket_assignees.ticket_id ON DELETE CASCADE: the assignees go with
--                    their ticket's copy.
--   agent_ticket_assignees.agent_user_id: no rule; users are deleted softly.
--
-- Indexes:
--   agent_ticket_assignees_ticket_id_agent_user_id_uk  one row per agent and
--       ticket; it leads with ticket_id, so it also serves that foreign key.
--   <table>_<column>_idx  every other foreign key.
--
-- Backfill: agent runs and their pull requests exist since V1_2_153, in the
-- tables the next migration moves into schema kaya. Every ticket that has an
-- agent among its live assignees, an agent run or an agent pull request is
-- copied with its current state, so the moved rows keep their ticket, and
-- every agent among its live assignees with it. A ticket copied only for a run
-- or a pull request gets no assignee rows: no agent is assigned to it.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kaya_agent_ticket_stage_enum AS ENUM ('TODO', 'IN_PROGRESS', 'WAITING_FOR_THIRD_PARTY', 'IN_REVIEW', 'DONE');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kaya.agent_tickets (
    ticket_id UUID NOT NULL,
    ticket_key VARCHAR(50) NOT NULL,
    title VARCHAR(500) NOT NULL,
    description TEXT,
    stage kaya_agent_ticket_stage_enum NOT NULL,
    deleted_at TIMESTAMP WITH TIME ZONE,
    organization_id UUID NOT NULL,
    board_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT agent_tickets_pk PRIMARY KEY (ticket_id),
    CONSTRAINT agent_tickets_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE
);

CREATE TABLE kaya.agent_ticket_assignees (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    ticket_id UUID NOT NULL,
    agent_user_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT agent_ticket_assignees_pk PRIMARY KEY (id),
    CONSTRAINT agent_ticket_assignees_ticket_id_agent_user_id_uk UNIQUE (ticket_id, agent_user_id),
    CONSTRAINT agent_ticket_assignees_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kaya.agent_tickets(ticket_id) ON DELETE CASCADE,
    CONSTRAINT agent_ticket_assignees_agent_user_id_fk FOREIGN KEY (agent_user_id) REFERENCES shrine.users(id)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX agent_tickets_organization_id_idx ON kaya.agent_tickets USING btree (organization_id);
CREATE INDEX agent_ticket_assignees_agent_user_id_idx ON kaya.agent_ticket_assignees USING btree (agent_user_id);

-- =====================================================
-- 4. Backfill
-- =====================================================

INSERT INTO kaya.agent_tickets
    (ticket_id, ticket_key, title, description, stage, deleted_at, organization_id, board_id, created_at, updated_at)
SELECT t.id, t.key, t.title, t.description, t.status::text::kaya_agent_ticket_stage_enum,
       CASE WHEN t.deleted THEN t.updated_at END, b.organization_id, t.board_id, now(), now()
FROM kazan.tickets t
JOIN kazan.boards b ON b.id = t.board_id
WHERE EXISTS (SELECT 1
              FROM kazan.ticket_assignees a
              JOIN shrine.users u ON u.id = a.user_id
              WHERE a.ticket_id = t.id AND a.deleted = FALSE AND u.kind = 'AGENT')
   OR EXISTS (SELECT 1 FROM kazan.ticket_agent_runs r WHERE r.ticket_id = t.id)
   OR EXISTS (SELECT 1 FROM kazan.ticket_agent_pull_requests p WHERE p.ticket_id = t.id);

INSERT INTO kaya.agent_ticket_assignees (id, ticket_id, agent_user_id, created_at, updated_at)
SELECT gen_random_uuid(), a.ticket_id, a.user_id, now(), now()
FROM kazan.ticket_assignees a
JOIN shrine.users u ON u.id = a.user_id
JOIN kaya.agent_tickets c ON c.ticket_id = a.ticket_id
WHERE a.deleted = FALSE AND u.kind = 'AGENT';
