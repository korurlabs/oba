-- Oba Database Schema - Kazan Create Pull Request Approval Check Alerts
-- V1_2_150__Kazan_Create_Pull_Request_Approval_Check_Alerts.sql
--
-- kazan.pull_request_approval_check_alerts records each passing "Kazan human
-- approval" check run that no stored approval explains and that oba has
-- already raised an incident for. check_run_id is GitHub's ID of the check run,
-- unique across GitHub, so one check raises one incident however many rounds
-- or instances see it. The row is written in the transaction that opens the
-- incident ticket: a failed report leaves no row, and the next round tries
-- again.
--
-- Delete rules:
--   organization_id foreign key ON DELETE CASCADE: deleting an organization
--                   deletes its records.
--
-- Indexes:
--   pull_request_approval_check_alerts_check_run_id_uk  one incident per check
--       run; the conflict target of the claim.
--   pull_request_approval_check_alerts_organization_id_idx  foreign key.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE kazan.pull_request_approval_check_alerts (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    check_run_id BIGINT NOT NULL,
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

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX pull_request_approval_check_alerts_organization_id_idx ON kazan.pull_request_approval_check_alerts USING btree (organization_id);
