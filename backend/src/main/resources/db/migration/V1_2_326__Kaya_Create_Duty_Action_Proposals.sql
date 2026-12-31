-- Oba Database Schema - Kaya: Create Duty Action Proposals
-- V1_2_326__Kaya_Create_Duty_Action_Proposals.sql
--
-- An agent that works on a standing duty proposes a marketing action instead of
-- running it. A proposal names the duty and the run that made it, and records
-- the kind of action, its values, why it is proposed and what is expected of
-- it. fingerprint is a digest of the kind and the values, so that the same
-- action is on record only once for a duty, whatever the reason says.
--
-- A proposal is never changed or deleted on its own.
--
-- action_values has no CHECK constraint: a failed CHECK prints the whole row,
-- values included, into the database log.
--
-- Delete rules:
--   duty_action_proposals_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its proposals with its duties and runs.
--   duty_action_proposals_duty_id_fk and duty_action_proposals_run_id_fk have
--     no delete rule: a duty or a run that has proposals cannot be deleted on
--     its own, so no proposal is erased or orphaned through them. They are not
--     RESTRICT, which would refuse the cascade of an organization's delete.
--
-- Indexes:
--   Every foreign key has one. duty_action_proposals_duty_id_fingerprint_uk
--     refuses a second proposal of the same action for a duty, serves the
--     lookup for one and serves the duty foreign key.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kaya_duty_action_kind_enum AS ENUM ('ADS_CAMPAIGN_PAUSE', 'TAGS_TAG_PAUSE', 'SOCIAL_POST_PUBLISH');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kaya.duty_action_proposals (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    action_values JSONB NOT NULL,
    reason VARCHAR(2000) NOT NULL,
    expectation VARCHAR(2000) NOT NULL,
    fingerprint VARCHAR(64) NOT NULL,
    kind kaya_duty_action_kind_enum NOT NULL,
    organization_id UUID NOT NULL,
    duty_id UUID NOT NULL,
    run_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT duty_action_proposals_pk PRIMARY KEY (id),
    CONSTRAINT duty_action_proposals_duty_id_fingerprint_uk UNIQUE (duty_id, fingerprint),
    CONSTRAINT duty_action_proposals_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT duty_action_proposals_duty_id_fk FOREIGN KEY (duty_id) REFERENCES kaya.duties(id),
    CONSTRAINT duty_action_proposals_run_id_fk FOREIGN KEY (run_id) REFERENCES kaya.agent_runs(id)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX duty_action_proposals_run_id_idx ON kaya.duty_action_proposals USING btree (run_id);
CREATE INDEX duty_action_proposals_organization_id_idx ON kaya.duty_action_proposals USING btree (organization_id);
