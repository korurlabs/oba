-- Oba Database Schema - Kaya: Add Lesson Review
-- V1_2_165__Kaya_Add_Lesson_Review.sql
--
-- Until now a lesson reached every later session of its organization or repository the
-- moment it was written, so only people could write one. Lessons now carry a status, and
-- only APPROVED lessons reach sessions: a lesson a machine adds, which may be an agent's,
-- and a lesson a MEMBER writes start as PROPOSED and wait until an ADMIN or OWNER who did
-- not write them approves or rejects them. An APPROVED lesson that stopped being true is
-- RETIRED instead of deleted, so its history stays readable.
--
-- Every existing lesson was written by a person and already reaches sessions, so every
-- existing row becomes APPROVED. The column has no default after this migration: every
-- writer names the status it means, so a new path that forgets it fails instead of
-- delivering a lesson nobody approved.
--
-- decided_by_user_id, decided_at and decision_reason describe the decision that set the
-- current status. They are empty for a lesson nobody decided on yet; REJECTED and
-- RETIRED only come from a decision, so they always have one.
--
-- kaya.lesson_evidence keeps why a lesson exists and how often it was needed again: one
-- PROPOSAL row for the event that led to a proposed lesson, and one RECURRENCE row for
-- each later event the lesson would have prevented. The excerpt is plain text quoted
-- from that event and the url points at it.
--
-- Delete rules:
--   lessons_decided_by_user_id_fk and lesson_evidence_user_id_fk have none, like
--     lessons_user_id_fk: the lesson outlives neither its author nor its reviewer.
--   lesson_evidence_lesson_id_fk ON DELETE CASCADE: deleting a lesson deletes its
--     evidence.
--
-- Indexes:
--   lessons_decided_by_user_id_idx serves the user foreign key.
--   lesson_evidence_lesson_id_created_at_idx serves the lesson foreign key, the evidence
--     of one lesson newest first, and the count of RECURRENCE rows after a decision.
--   lesson_evidence_user_id_idx serves the user foreign key.

-- =====================================================
-- 1. Create enum types
-- =====================================================

CREATE TYPE lesson_lesson_status_enum AS ENUM ('PROPOSED', 'APPROVED', 'REJECTED', 'RETIRED');
CREATE TYPE lesson_lesson_evidence_kind_enum AS ENUM ('PROPOSAL', 'RECURRENCE');
CREATE TYPE lesson_lesson_evidence_source_enum AS ENUM ('PLAN_CHANGES_REQUESTED', 'PR_REVIEW', 'CI_FAILURE', 'HUMAN_CORRECTION');

-- =====================================================
-- 2. kaya.lessons
-- =====================================================

-- The default fills the existing rows only and is dropped right after.
ALTER TABLE kaya.lessons ADD COLUMN status lesson_lesson_status_enum NOT NULL DEFAULT 'APPROVED';
ALTER TABLE kaya.lessons ALTER COLUMN status DROP DEFAULT;

ALTER TABLE kaya.lessons ADD COLUMN decided_by_user_id UUID;
ALTER TABLE kaya.lessons ADD COLUMN decided_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE kaya.lessons ADD COLUMN decision_reason VARCHAR(500);

ALTER TABLE kaya.lessons ADD CONSTRAINT lessons_decided_by_user_id_fk
    FOREIGN KEY (decided_by_user_id) REFERENCES shrine.users(id);

ALTER TABLE kaya.lessons ADD CONSTRAINT lessons_decision_ck CHECK (
    ((decided_by_user_id IS NULL) AND (decided_at IS NULL) AND (decision_reason IS NULL))
    OR ((decided_by_user_id IS NOT NULL) AND (decided_at IS NOT NULL)));

ALTER TABLE kaya.lessons ADD CONSTRAINT lessons_decision_reason_ck CHECK (
    (decision_reason IS NULL)
    OR ((char_length((decision_reason)::text) >= 1) AND (char_length((decision_reason)::text) <= 500)));

ALTER TABLE kaya.lessons ADD CONSTRAINT lessons_status_decided_ck CHECK (
    (status IN ('PROPOSED'::lesson_lesson_status_enum, 'APPROVED'::lesson_lesson_status_enum))
    OR (decided_at IS NOT NULL));

CREATE INDEX lessons_decided_by_user_id_idx ON kaya.lessons USING btree (decided_by_user_id);

-- =====================================================
-- 3. kaya.lesson_evidence
-- =====================================================

CREATE TABLE kaya.lesson_evidence (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    lesson_id UUID NOT NULL,
    user_id UUID NOT NULL,
    kind lesson_lesson_evidence_kind_enum NOT NULL,
    source lesson_lesson_evidence_source_enum NOT NULL,
    url VARCHAR(500) NOT NULL,
    excerpt TEXT NOT NULL,
    claude_session_id VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT lesson_evidence_pk PRIMARY KEY (id),
    CONSTRAINT lesson_evidence_url_ck CHECK (((url)::text ~ '^https://')),
    CONSTRAINT lesson_evidence_excerpt_ck CHECK (((char_length(excerpt) >= 1) AND (char_length(excerpt) <= 2000))),
    CONSTRAINT lesson_evidence_lesson_id_fk FOREIGN KEY (lesson_id) REFERENCES kaya.lessons(id) ON DELETE CASCADE,
    CONSTRAINT lesson_evidence_user_id_fk FOREIGN KEY (user_id) REFERENCES shrine.users(id)
);

CREATE INDEX lesson_evidence_lesson_id_created_at_idx ON kaya.lesson_evidence USING btree (lesson_id, created_at);
CREATE INDEX lesson_evidence_user_id_idx ON kaya.lesson_evidence USING btree (user_id);
