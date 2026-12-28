-- Oba Database Schema - Kaya: Create Duty Journal Entries
-- V1_2_321__Kaya_Create_Duty_Journal_Entries.sql
--
-- An agent that works on a standing duty keeps a journal of it. An entry names
-- the duty and the run that wrote it, and records what the run saw, what it did
-- and why. The time of an entry is created_at.
--
-- The journal is append-only: an entry is never changed or deleted on its own.
--
-- Delete rules:
--   duty_journal_entries_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its journal entries with its duties and runs.
--   duty_journal_entries_duty_id_fk and duty_journal_entries_run_id_fk have no
--     delete rule: a duty or a run that has entries cannot be deleted on its
--     own, so the journal is never erased or orphaned through them. They are
--     not RESTRICT, which would refuse the cascade of an organization's delete.
--
-- Indexes:
--   Every foreign key has one. duty_journal_entries_duty_id_created_at_id_idx
--     serves the latest entries of a duty, newest first, and the duty foreign
--     key.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE kaya.duty_journal_entries (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    observation VARCHAR(2000) NOT NULL,
    action VARCHAR(2000) NOT NULL,
    reason VARCHAR(2000) NOT NULL,
    organization_id UUID NOT NULL,
    duty_id UUID NOT NULL,
    run_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT duty_journal_entries_pk PRIMARY KEY (id),
    CONSTRAINT duty_journal_entries_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT duty_journal_entries_duty_id_fk FOREIGN KEY (duty_id) REFERENCES kaya.duties(id),
    CONSTRAINT duty_journal_entries_run_id_fk FOREIGN KEY (run_id) REFERENCES kaya.agent_runs(id)
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX duty_journal_entries_duty_id_created_at_id_idx ON kaya.duty_journal_entries USING btree (duty_id, created_at, id);
CREATE INDEX duty_journal_entries_run_id_idx ON kaya.duty_journal_entries USING btree (run_id);
CREATE INDEX duty_journal_entries_organization_id_idx ON kaya.duty_journal_entries USING btree (organization_id);
