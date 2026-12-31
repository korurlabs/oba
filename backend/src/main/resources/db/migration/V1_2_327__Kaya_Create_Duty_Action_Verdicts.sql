-- Oba Database Schema - Kaya: Create Duty Action Verdicts
-- V1_2_327__Kaya_Create_Duty_Action_Verdicts.sql
--
-- A reviewer agent judges an action that was proposed for a standing duty. A
-- verdict names the proposal and the reviewer, and records the decision and why
-- it was given. A proposal has at most one verdict.
--
-- A verdict is never changed or deleted on its own.
--
-- reason has no CHECK constraint: a failed CHECK prints the whole row into the
-- database log. A missing required column prints the row too, so the service
-- must refuse missing input before the insert.
--
-- Delete rules:
--   duty_action_verdicts_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its verdicts, as it does its proposals.
--   duty_action_verdicts_proposal_id_fk has no delete rule: a proposal that has
--     a verdict cannot be deleted on its own, so no verdict is erased with it.
--     It is not RESTRICT, which would refuse the cascade of an organization's
--     delete.
--   duty_action_verdicts_reviewer_agent_user_id_fk has no delete rule: a
--     reviewer that has verdicts cannot be deleted, because a verdict must keep
--     saying who gave it.
--
-- Indexes:
--   Every foreign key has one. duty_action_verdicts_proposal_id_uk refuses a
--     second verdict for a proposal, serves the lookup for one and serves the
--     proposal foreign key.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kaya_duty_action_decision_enum AS ENUM ('APPROVED', 'REFUSED');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kaya.duty_action_verdicts (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    reason VARCHAR(2000) NOT NULL,
    decision kaya_duty_action_decision_enum NOT NULL,
    proposal_id UUID NOT NULL,
    organization_id UUID NOT NULL,
    reviewer_agent_user_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT duty_action_verdicts_pk PRIMARY KEY (id),
    CONSTRAINT duty_action_verdicts_proposal_id_uk UNIQUE (proposal_id),
    CONSTRAINT duty_action_verdicts_proposal_id_fk FOREIGN KEY (proposal_id) REFERENCES kaya.duty_action_proposals(id),
    CONSTRAINT duty_action_verdicts_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT duty_action_verdicts_reviewer_agent_user_id_fk FOREIGN KEY (reviewer_agent_user_id) REFERENCES shrine.users(id)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX duty_action_verdicts_organization_id_idx ON kaya.duty_action_verdicts USING btree (organization_id);
CREATE INDEX duty_action_verdicts_reviewer_agent_user_id_idx ON kaya.duty_action_verdicts USING btree (reviewer_agent_user_id);
