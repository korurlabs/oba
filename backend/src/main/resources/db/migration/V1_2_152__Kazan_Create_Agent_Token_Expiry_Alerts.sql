-- Oba Database Schema - Kazan Create Agent Token Expiry Alerts
-- V1_2_152__Kazan_Create_Agent_Token_Expiry_Alerts.sql
--
-- kazan.agent_token_expiry_alerts records each API token of an agent for which
-- oba raised the incident that the token ends soon: the agent's own token and
-- the Kaya machine token whose user is the agent. One row per token, so the
-- incident is raised once however many daily runs or instances see the token,
-- also after its ticket was closed. A rotated token is a new row of
-- dojo.api_tokens and is alerted on in its own last month.
-- The row is written in the transaction that opens the incident ticket: a
-- failed report leaves no row, and the next daily run tries again.
--
-- Delete rules:
--   api_token_id    ON DELETE CASCADE: a deleted token needs no record.
--   organization_id ON DELETE CASCADE: deleting an organization deletes its
--                   records.
--
-- Indexes:
--   agent_token_expiry_alerts_api_token_id_uk  one incident per token; the
--       conflict target of the claim; also serves the token foreign key.
--   agent_token_expiry_alerts_organization_id_idx  foreign key.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE kazan.agent_token_expiry_alerts (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    api_token_id UUID NOT NULL,
    organization_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT agent_token_expiry_alerts_pk PRIMARY KEY (id),
    CONSTRAINT agent_token_expiry_alerts_api_token_id_uk UNIQUE (api_token_id),
    CONSTRAINT agent_token_expiry_alerts_api_token_id_fk FOREIGN KEY (api_token_id) REFERENCES dojo.api_tokens(id) ON DELETE CASCADE,
    CONSTRAINT agent_token_expiry_alerts_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX agent_token_expiry_alerts_organization_id_idx ON kazan.agent_token_expiry_alerts USING btree (organization_id);
