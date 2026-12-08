-- Oba Database Schema - Kaya: Add CLOSED To Plan Review State Enum
-- V1_2_186__Kaya_Add_Closed_To_Plan_Review_State_Enum.sql
--
-- Extends plan_plan_review_state_enum with CLOSED: a plan nobody decided while
-- the session that wrote its latest version ran. Once that session has ended no
-- session waits for the verdict any more, so the plan leaves the list of plans
-- that wait for review. A reviewer may still decide it, and a new version opens
-- it again.
-- Alone in its file: a new enum value cannot be used in the transaction that adds
-- it, and the next migration closes the plans of sessions that already ended.

ALTER TYPE plan_plan_review_state_enum ADD VALUE IF NOT EXISTS 'CLOSED';
