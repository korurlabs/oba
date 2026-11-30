-- Oba Database Schema - Kazan Create Pull Request Approval Check Alerts
-- V1_2_150__Kazan_Create_Pull_Request_Approval_Check_Alerts.sql
--
-- kazan.pull_request_approval_check_alerts records each incident oba raised
-- about "Kazan human approval" check runs, so the incident is raised once
-- however many rounds or instances see its cause. A row is one of two kinds:
--   check_run_id set:  a passing check run that no stored approval explains.
--                      check_run_id is GitHub's ID of the check run, unique
--                      across GitHub.
--   check_run_id null: a head commit carrying more approval check runs than
--                      oba reads, so a passing one may hide among them; one
--                      row per organization, repository and head.
-- The row is written in the transaction that opens the incident ticket: a
-- failed report leaves no row, and the next round tries again.
--
-- kazan.pull_request_approval_check_marks holds, per organization and
-- repository, the start of the newest round that read the repository without
-- a GitHub error. The next round reads the pull requests closed since then
-- (with an overlap), so a pull request merged between two rounds, or while
-- oba was down, is still read. repository_full_name is lower-cased, because
-- GitHub compares repository names ignoring case.
--
-- Delete rules:
--   organization_id foreign keys ON DELETE CASCADE: deleting an organization
--                   deletes its records and marks.
--
-- Indexes:
--   pull_request_approval_check_alerts_check_run_id_uk  one incident per check
--       run; the conflict target of the check run claim.
--   pull_request_approval_check_alerts_head_uk  one incident per head whose
--       check runs exceed the read limit; the conflict target of the head
--       claim.
--   pull_request_approval_check_alerts_organization_id_idx  foreign key.
--   pull_request_approval_check_marks_organization_repository_uk
--       one mark per repository; the conflict target of the advance; also
--       serves the foreign key.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE kazan.pull_request_approval_check_alerts (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    check_run_id BIGINT,
    repository_full_name VARCHAR(200) NOT NULL,
    pr_number INTEGER NOT NULL,
    head_sha CHAR(40) NOT NULL,
    organization_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pull_request_approval_check_alerts_pk PRIMARY KEY (id),
    CONSTRAINT pull_request_approval_check_alerts_check_run_id_uk UNIQUE (check_run_id),
    CONSTRAINT pull_request_approval_check_alerts_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE
);

CREATE TABLE kazan.pull_request_approval_check_marks (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    repository_full_name VARCHAR(200) NOT NULL,
    checked_until TIMESTAMP WITH TIME ZONE NOT NULL,
    organization_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pull_request_approval_check_marks_pk PRIMARY KEY (id),
    CONSTRAINT pull_request_approval_check_marks_organization_repository_uk UNIQUE (organization_id, repository_full_name),
    CONSTRAINT pull_request_approval_check_marks_repository_full_name_ck CHECK (repository_full_name = lower(repository_full_name)),
    CONSTRAINT pull_request_approval_check_marks_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE UNIQUE INDEX pull_request_approval_check_alerts_head_uk ON kazan.pull_request_approval_check_alerts (organization_id, repository_full_name, head_sha) WHERE check_run_id IS NULL;
CREATE INDEX pull_request_approval_check_alerts_organization_id_idx ON kazan.pull_request_approval_check_alerts USING btree (organization_id);
