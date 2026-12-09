-- Oba Database Schema - Kazan: Create Compliance Risk Reviews
-- V1_2_200__Kazan_Create_Compliance_Risk_Reviews.sql
--
-- ISO/IEC 27001 asks for a dated record that the risk owners approved the treatment
-- plan and accepted the residual risk (6.1.3 f), and for risk assessment at planned
-- intervals (8.2). kazan.compliance_risk_reviews is that record: one row per review of
-- a risk, with the review date, the outcome, a note and the date of the next review.
-- Reviews are append-only: the application never changes or deletes one, and a
-- correction is a new review. kazan.compliance_risk_review_reviewers holds the members
-- who took part, as plain user ids.
--
-- The risk keeps the date of its last review and of its next one in last_reviewed_at
-- and next_review_at, both null until the first review, so the register can list the
-- risks whose next review has passed or was never planned.
--
-- The approval check of kazan.compliance_risks takes IN_REVIEW (V1_2_199): an APPROVED
-- risk has its date and approvers, a DRAFT neither, and a risk IN_REVIEW both or neither.
--
-- created_by_id and user_id carry no foreign key to shrine.users: a review is an audit
-- record and keeps the ids of the members who wrote it and took part after they leave.
-- Their names are read from the identity domain and are absent once a user is gone.
--
-- Delete rules:
--   compliance_risk_reviews_risk_id_fk ON DELETE CASCADE: deleting a risk row deletes
--     its reviews. Risks are soft deleted, so only an organization delete removes one;
--     the reviews of a soft deleted risk stay and are not read.
--   compliance_risk_review_reviewers_review_id_fk ON DELETE CASCADE: the reviewers of a
--     review go with it.
--
-- Indexes:
--   compliance_risks_organization_id_next_review_at_idx serves the overdue filter and the
--     sort by next review of the register.
--   compliance_risk_reviews_risk_id_reviewed_on_idx serves the risk foreign key and the
--     history of a risk, newest review first.
--   The primary key of compliance_risk_review_reviewers leads with review_id and serves
--     that foreign key.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_compliance_risk_review_outcome_enum AS ENUM ('APPROVED', 'RESIDUAL_ACCEPTED', 'CHANGED', 'NO_CHANGE');

-- =====================================================
-- 2. Alter tables
-- =====================================================

ALTER TABLE kazan.compliance_risks
    ADD COLUMN last_reviewed_at DATE NULL,
    ADD COLUMN next_review_at DATE NULL;

-- The register never shows an approval nobody gave, nor a draft with approval data; a risk under
-- review keeps its last approval or has none.
ALTER TABLE kazan.compliance_risks DROP CONSTRAINT compliance_risks_approval_ck;
ALTER TABLE kazan.compliance_risks ADD CONSTRAINT compliance_risks_approval_ck CHECK (
    (approval = 'APPROVED' AND approved_on IS NOT NULL AND approved_by IS NOT NULL AND btrim(approved_by) <> '')
    OR (approval = 'DRAFT' AND approved_on IS NULL AND approved_by IS NULL)
    OR (approval = 'IN_REVIEW' AND approved_on IS NULL AND approved_by IS NULL)
    OR (approval = 'IN_REVIEW' AND approved_on IS NOT NULL AND approved_by IS NOT NULL AND btrim(approved_by) <> ''));

-- =====================================================
-- 3. Create tables
-- =====================================================

-- One review of a risk by its owners; never changed or deleted by the application.
CREATE TABLE kazan.compliance_risk_reviews (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    risk_id UUID NOT NULL,
    reviewed_on DATE NOT NULL,
    outcome kazan_compliance_risk_review_outcome_enum NOT NULL,
    note VARCHAR(2000) NOT NULL,
    -- The date the owners plan the next review for; after reviewed_on.
    next_review_at DATE NOT NULL,
    created_by_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_risk_reviews_pk PRIMARY KEY (id),
    CONSTRAINT compliance_risk_reviews_risk_id_fk FOREIGN KEY (risk_id) REFERENCES kazan.compliance_risks (id) ON DELETE CASCADE,
    CONSTRAINT compliance_risk_reviews_note_ck CHECK (btrim(note) <> ''),
    CONSTRAINT compliance_risk_reviews_next_review_at_ck CHECK (next_review_at > reviewed_on)
);

-- The members who took part in a review, as plain user ids.
CREATE TABLE kazan.compliance_risk_review_reviewers (
    review_id UUID NOT NULL,
    user_id UUID NOT NULL,
    CONSTRAINT compliance_risk_review_reviewers_pk PRIMARY KEY (review_id, user_id),
    CONSTRAINT compliance_risk_review_reviewers_review_id_fk FOREIGN KEY (review_id) REFERENCES kazan.compliance_risk_reviews (id) ON DELETE CASCADE
);

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX compliance_risks_organization_id_next_review_at_idx ON kazan.compliance_risks USING btree (organization_id, next_review_at);
CREATE INDEX compliance_risk_reviews_risk_id_reviewed_on_idx ON kazan.compliance_risk_reviews USING btree (risk_id, reviewed_on DESC, created_at DESC);
