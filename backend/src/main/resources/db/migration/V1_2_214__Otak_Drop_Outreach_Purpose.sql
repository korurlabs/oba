-- Oba Database Schema - Otak: Drop Outreach Purpose
-- V1_2_214__Otak_Drop_Outreach_Purpose.sql
--
-- An outreach no longer carries a purpose. Labelling rehearsal outreaches as
-- TEST still left them in the list as outreaches of their own; a test is now a
-- test send kept under the real outreach instead. The purpose column and its
-- enum type therefore go, and the label of every existing row is dropped with
-- them: no TEST row is relabelled or deleted here.
--
-- The column has no index, constraint or foreign key of its own, and no other
-- object uses the enum type, so the column goes first and the type after it.

-- =====================================================
-- 1. Drop column
-- =====================================================

ALTER TABLE otak.outreaches DROP COLUMN purpose;

-- =====================================================
-- 2. Drop enums
-- =====================================================

DROP TYPE otak_outreach_purpose_enum;
