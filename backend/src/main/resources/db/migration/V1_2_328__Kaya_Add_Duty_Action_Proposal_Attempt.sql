-- Oba Database Schema - Kaya: Add Duty Action Proposal Attempt
-- V1_2_328__Kaya_Add_Duty_Action_Proposal_Attempt.sql
--
-- An action of a standing duty may be proposed again once its earlier proposal
-- has expired or was refused long enough ago. Each such proposal is a new row,
-- and attempt numbers the proposals of the same action for a duty, from 1.
--
-- This replaces the rule that an action is on record only once for a duty: the
-- same action is now on record once per attempt. The application decides when a
-- next attempt is allowed.
--
-- The default of 1 makes every existing proposal the first attempt. It stays,
-- because the previous release still inserts without the column during a
-- rollout.
--
-- attempt has no CHECK constraint: a failed CHECK prints the whole row, with
-- text written by an agent, into the database log.
--
-- Delete rules: no foreign key is added or changed.
--
-- Indexes:
--   duty_action_proposals_duty_id_fingerprint_attempt_uk replaces
--     duty_action_proposals_duty_id_fingerprint_uk. It refuses a second proposal
--     with the same attempt, which also stops two proposals of an action made at
--     the same time. Its leading columns serve the lookup of an action and the
--     duty foreign key, so no other index is needed.

-- =====================================================
-- 1. Add the attempt of a duty action proposal
-- =====================================================

ALTER TABLE kaya.duty_action_proposals
    ADD COLUMN attempt INTEGER NOT NULL DEFAULT 1,
    DROP CONSTRAINT duty_action_proposals_duty_id_fingerprint_uk,
    ADD CONSTRAINT duty_action_proposals_duty_id_fingerprint_attempt_uk UNIQUE (duty_id, fingerprint, attempt);
