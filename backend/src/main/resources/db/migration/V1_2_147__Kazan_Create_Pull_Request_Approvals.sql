-- Oba Database Schema - Kazan Create Pull Request Approvals
-- V1_2_147__Kazan_Create_Pull_Request_Approvals.sql
--
-- kazan.pull_request_approvals holds the approval a person gives to one pull
-- request at one head commit. The approval is bound to head_sha, so a push
-- after it needs a new approval. warnings lists the protected paths the pull
-- request changed.
--
-- kazan.pull_request_pushers records who opened or pushed to a pull request,
-- as GitHub reports it for each webhook delivery. The approval check reads it
-- to refuse an approver who also pushed. github_delivery_id is unique, so a
-- delivery that GitHub sends again stores nothing twice.
--
-- Delete rules:
--   organization_id foreign keys ON DELETE CASCADE: deleting an organization
--                   deletes its approvals and its recorded pushers.
--   pull_request_approvals_approved_by_user_id_fk has no delete rule (the
--                   default refuses the delete): an approval is an audit
--                   record, and users are soft deleted, so it keeps its
--                   decider.
--   pull_request_approvals_linked_ticket_id_fk ON DELETE SET NULL: the
--                   approval outlives a deleted ticket.
--
-- Indexes:
--   pull_request_approvals_repository_pr_number_head_sha_uk  one
--       approval per pull request and head commit; serves the lookup of the
--       approvals of a pull request.
--   pull_request_approvals_organization_id_idx   foreign key.
--   pull_request_approvals_approved_by_user_id_idx  foreign key.
--   pull_request_approvals_linked_ticket_id_idx  foreign key, and the lookup
--       of the approvals of a ticket.
--   pull_request_pushers_github_delivery_id_uk   idempotent delivery.
--   pull_request_pushers_repository_full_name_pr_number_idx  the pushers of
--       one pull request.
--   pull_request_pushers_organization_id_idx     foreign key.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_pull_request_pusher_action_enum AS ENUM ('OPENED', 'SYNCHRONIZE');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kazan.pull_request_approvals (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    repository_full_name VARCHAR(200) NOT NULL,
    pr_number INTEGER NOT NULL,
    head_sha CHAR(40) NOT NULL,
    check_run_id BIGINT,
    warnings TEXT[] NOT NULL DEFAULT '{}',
    approved_at TIMESTAMP WITH TIME ZONE NOT NULL,
    organization_id UUID NOT NULL,
    approved_by_user_id UUID NOT NULL,
    linked_ticket_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pull_request_approvals_pk PRIMARY KEY (id),
    CONSTRAINT pull_request_approvals_repository_pr_number_head_sha_uk UNIQUE (repository_full_name, pr_number, head_sha),
    CONSTRAINT pull_request_approvals_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT pull_request_approvals_approved_by_user_id_fk FOREIGN KEY (approved_by_user_id) REFERENCES shrine.users(id),
    CONSTRAINT pull_request_approvals_linked_ticket_id_fk FOREIGN KEY (linked_ticket_id) REFERENCES kazan.tickets(id) ON DELETE SET NULL
);

CREATE TABLE kazan.pull_request_pushers (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    repository_full_name VARCHAR(200) NOT NULL,
    pr_number INTEGER NOT NULL,
    sender_login VARCHAR(100) NOT NULL,
    head_sha CHAR(40) NOT NULL,
    github_delivery_id VARCHAR(64) NOT NULL,
    action kazan_pull_request_pusher_action_enum NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL,
    organization_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pull_request_pushers_pk PRIMARY KEY (id),
    CONSTRAINT pull_request_pushers_github_delivery_id_uk UNIQUE (github_delivery_id),
    CONSTRAINT pull_request_pushers_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX pull_request_approvals_organization_id_idx ON kazan.pull_request_approvals USING btree (organization_id);
CREATE INDEX pull_request_approvals_approved_by_user_id_idx ON kazan.pull_request_approvals USING btree (approved_by_user_id);
CREATE INDEX pull_request_approvals_linked_ticket_id_idx ON kazan.pull_request_approvals USING btree (linked_ticket_id) WHERE linked_ticket_id IS NOT NULL;
CREATE INDEX pull_request_pushers_organization_id_idx ON kazan.pull_request_pushers USING btree (organization_id);
CREATE INDEX pull_request_pushers_repository_full_name_pr_number_idx ON kazan.pull_request_pushers USING btree (repository_full_name, pr_number);
