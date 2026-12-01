-- Oba Database Schema - Kazan Create Agent Pull Request Deliveries
-- V1_2_157__Kazan_Create_Agent_Pull_Request_Deliveries.sql
--
-- kazan.agent_pull_request_deliveries records each GitHub webhook delivery
-- that changed a pull request an agent run opened: a push, a merge or close,
-- a review comment that counts, or a finished workflow run. GitHub sends a
-- delivery again with the same delivery ID when it is redelivered by hand or
-- by a retry. The row is written in the transaction that applies the
-- delivery, and github_delivery_id is unique, so a redelivery finds its row
-- and changes nothing twice: an old push never moves the head back and a
-- failed workflow run never queues a second fix. A delivery whose change
-- fails rolls its row back with it, so a redelivery applies it then.
--
-- Delete rules:
--   organization_id foreign key ON DELETE CASCADE: deleting an organization
--                   deletes its recorded deliveries.
--   agent_pull_request_id foreign key ON DELETE CASCADE: the record only
--                   serves the pull request row it changed.
--
-- Indexes:
--   agent_pull_request_deliveries_github_delivery_id_uk  idempotent delivery.
--   agent_pull_request_deliveries_organization_id_idx    foreign key.
--   agent_pull_request_deliveries_agent_pull_request_id_idx  foreign key.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE kazan.agent_pull_request_deliveries (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    github_delivery_id VARCHAR(64) NOT NULL,
    event VARCHAR(64) NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL,
    organization_id UUID NOT NULL,
    agent_pull_request_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT agent_pull_request_deliveries_pk PRIMARY KEY (id),
    CONSTRAINT agent_pull_request_deliveries_github_delivery_id_uk UNIQUE (github_delivery_id),
    CONSTRAINT agent_pull_request_deliveries_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT agent_pull_request_deliveries_agent_pull_request_id_fk FOREIGN KEY (agent_pull_request_id) REFERENCES kazan.ticket_agent_pull_requests(id) ON DELETE CASCADE
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX agent_pull_request_deliveries_organization_id_idx ON kazan.agent_pull_request_deliveries USING btree (organization_id);
CREATE INDEX agent_pull_request_deliveries_agent_pull_request_id_idx ON kazan.agent_pull_request_deliveries USING btree (agent_pull_request_id);
