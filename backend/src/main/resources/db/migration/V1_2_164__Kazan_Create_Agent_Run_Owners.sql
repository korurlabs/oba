-- Oba Database Schema - Kazan Create Agent Run Owners
-- V1_2_164__Kazan_Create_Agent_Run_Owners.sql
--
-- kazan.agent_run_owners is Kazan's own copy of every agent run on one of its
-- tickets, for the four-eyes rule of pull request approval: no person who
-- owned the agent of a run of a pull request's ticket, when that run was
-- created, may approve the pull request alone, and neither may the agent's
-- current owner. An agent can change hands between the run that opened the
-- pull request and a later run that pushed to it, so the owner is kept per
-- run. Kazan reads this table instead of Kaya's runs, so neither app reads
-- the other's tables.
--
-- Kaya publishes an event inside the transaction that stores a run, and
-- another inside the transaction that links the pull request the run opened;
-- Kazan writes this table synchronously in the same transaction, so a run or
-- a link never commits without its copy. A run row is written once; the link
-- sets repository_full_name and pr_number on the row of the run that opened
-- the pull request. No row is backfilled: no agent run existed before this
-- table.
--
-- Columns:
--   agent_run_id          Kaya's ID of the run; no foreign key, so Kazan does
--                         not depend on Kaya's schema.
--   repository_full_name  repository as "owner/name", as GitHub spelled it;
--                         set with pr_number only on the run that opened the
--                         pull request, null on every other run.
--   pr_number             the pull request number.
--   agent_owner_user_id   the person who owned the agent when the run was
--                         created.
--
-- Delete rules:
--   organization_id ON DELETE CASCADE: deleting an organization deletes its
--                   copies.
--   ticket_id       ON DELETE CASCADE: tickets are deleted softly, and a
--                   ticket removed for good takes its copies along.
--   agent_user_id, agent_owner_user_id: no rule; users are deleted softly,
--                   and a deleted agent still gives its current owner.
--
-- Indexes:
--   agent_run_owners_agent_run_id_uk  one row per run; the conflict target of
--       both writes.
--   agent_run_owners_pull_request_idx  the run that opened a pull request,
--       found by repository ignoring case, as GitHub compares names.
--   agent_run_owners_<column>_idx  every foreign key; ticket_id also finds
--       every run of the pull request's ticket.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE kazan.agent_run_owners (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    agent_run_id UUID NOT NULL,
    repository_full_name VARCHAR(200),
    pr_number INTEGER,
    organization_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    agent_user_id UUID NOT NULL,
    agent_owner_user_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT agent_run_owners_pk PRIMARY KEY (id),
    CONSTRAINT agent_run_owners_agent_run_id_uk UNIQUE (agent_run_id),
    CONSTRAINT agent_run_owners_pull_request_ck CHECK ((repository_full_name IS NULL) = (pr_number IS NULL)),
    CONSTRAINT agent_run_owners_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT agent_run_owners_ticket_id_fk FOREIGN KEY (ticket_id) REFERENCES kazan.tickets(id) ON DELETE CASCADE,
    CONSTRAINT agent_run_owners_agent_user_id_fk FOREIGN KEY (agent_user_id) REFERENCES shrine.users(id),
    CONSTRAINT agent_run_owners_agent_owner_user_id_fk FOREIGN KEY (agent_owner_user_id) REFERENCES shrine.users(id)
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX agent_run_owners_pull_request_idx ON kazan.agent_run_owners USING btree (organization_id, lower(repository_full_name), pr_number) WHERE repository_full_name IS NOT NULL;
CREATE INDEX agent_run_owners_organization_id_idx ON kazan.agent_run_owners USING btree (organization_id);
CREATE INDEX agent_run_owners_ticket_id_idx ON kazan.agent_run_owners USING btree (ticket_id);
CREATE INDEX agent_run_owners_agent_user_id_idx ON kazan.agent_run_owners USING btree (agent_user_id);
CREATE INDEX agent_run_owners_agent_owner_user_id_idx ON kazan.agent_run_owners USING btree (agent_owner_user_id);
