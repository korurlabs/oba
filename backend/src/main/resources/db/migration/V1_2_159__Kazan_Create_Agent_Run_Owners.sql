-- Oba Database Schema - Kazan Create Agent Run Owners
-- V1_2_159__Kazan_Create_Agent_Run_Owners.sql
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
-- the pull request.
--
-- Agent runs exist before this table, since the release that stored them in
-- kazan.ticket_agent_runs (V1_2_153), so every run that migration moved gets
-- its row here, with the pull request it opened, and the four-eyes rule holds
-- for the pull requests of those runs. The previous release keeps writing
-- runs and pull requests during a rolling update and after a rollback,
-- through the old names, and publishes no event; two triggers on the moved
-- tables write the same rows, with the same statements as Kazan's own, so a
-- row that both write is written once. The release after this one drops the
-- triggers with the old names.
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

-- =====================================================
-- 3. Backfill the runs that exist
-- =====================================================

INSERT INTO kazan.agent_run_owners
    (id, agent_run_id, repository_full_name, pr_number, organization_id, ticket_id, agent_user_id,
     agent_owner_user_id, created_at, updated_at)
SELECT gen_random_uuid(), r.id, p.repository_full_name, p.number, r.organization_id, r.ticket_id,
       r.agent_user_id, r.agent_owner_user_id, r.created_at, now()
FROM kaya.agent_runs r
JOIN kazan.tickets t ON t.id = r.ticket_id
LEFT JOIN LATERAL (SELECT q.repository_full_name, q.number
                   FROM kaya.agent_pull_requests q
                   WHERE q.agent_run_id = r.id
                   ORDER BY q.created_at, q.id
                   LIMIT 1) p ON TRUE
ON CONFLICT ON CONSTRAINT agent_run_owners_agent_run_id_uk DO NOTHING;

-- =====================================================
-- 4. Keep the rows of the previous release's runs
-- =====================================================

CREATE FUNCTION kazan.record_agent_run_owner() RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.ticket_id IS NOT NULL THEN
        INSERT INTO kazan.agent_run_owners
            (id, agent_run_id, organization_id, ticket_id, agent_user_id, agent_owner_user_id, created_at, updated_at)
        VALUES (gen_random_uuid(), NEW.id, NEW.organization_id, NEW.ticket_id, NEW.agent_user_id,
                NEW.agent_owner_user_id, now(), now())
        ON CONFLICT ON CONSTRAINT agent_run_owners_agent_run_id_uk DO NOTHING;
    END IF;
    RETURN NEW;
END
$$;

CREATE FUNCTION kazan.record_agent_run_owner_pull_request() RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    UPDATE kazan.agent_run_owners
    SET repository_full_name = NEW.repository_full_name,
        pr_number = NEW.number,
        updated_at = now()
    WHERE agent_run_id = NEW.agent_run_id;
    RETURN NEW;
END
$$;

CREATE TRIGGER agent_runs_record_owner_trg
    AFTER INSERT ON kaya.agent_runs
    FOR EACH ROW EXECUTE FUNCTION kazan.record_agent_run_owner();

CREATE TRIGGER agent_pull_requests_record_owner_trg
    AFTER INSERT ON kaya.agent_pull_requests
    FOR EACH ROW EXECUTE FUNCTION kazan.record_agent_run_owner_pull_request();
