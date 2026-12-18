-- Oba Database Schema - Otak: Add Outreach Purpose
-- V1_2_213__Otak_Add_Outreach_Purpose.sql
--
-- An outreach is either a real reach-out to a relation or a test sent to try a
-- template, a signature or the send path. The purpose tells them apart so that
-- test outreaches can be filtered out of the list.
--
-- Every existing row becomes REAL through the column default. No row is
-- relabelled here: marking the existing test outreaches is a business decision
-- made through the application.
--
-- Constraints:
--   outreaches.purpose is NOT NULL with default 'REAL'.
--
-- Indexes: none. The list filter always runs together with organization_id,
-- and two values are not selective enough to justify an index.
--
-- Delete rules: none change. The column is plain data and has no foreign key.

-- =====================================================
-- 1. Create enum type
-- =====================================================

CREATE TYPE otak_outreach_purpose_enum AS ENUM ('REAL', 'TEST');

-- =====================================================
-- 2. Add column
-- =====================================================

ALTER TABLE otak.outreaches
    ADD COLUMN purpose otak_outreach_purpose_enum NOT NULL DEFAULT 'REAL';
