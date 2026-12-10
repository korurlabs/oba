-- Oba Database Schema - Kazan: Add Compliance Risk In Review
-- V1_2_199__Kazan_Add_Compliance_Risk_In_Review.sql
--
-- Adds the approval state IN_REVIEW between DRAFT and APPROVED: the risk owners are
-- reassessing the risk. A risk under review keeps its last approval date and approvers,
-- or has neither, so the last approval stays visible while the review runs.
--
-- Alone in its file: a new enum value cannot be used in the transaction that adds it,
-- and V1_2_200 uses IN_REVIEW in the approval check constraint of kazan.compliance_risks.

ALTER TYPE kazan_compliance_risk_approval_enum ADD VALUE IF NOT EXISTS 'IN_REVIEW' AFTER 'DRAFT';
