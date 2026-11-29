-- Oba Database Schema - Kazan: Drop Security Board
-- V1_2_142__Kazan_Drop_Security_Board.sql
--
-- The security board is removed from Kazan. Its two stores go with it:
-- kazan.organization_settings (created as kaizen.organization_settings in
-- V1_2_87, schema renamed in V1_2_127), whose only setting was security_board_id,
-- and the older column shrine.organizations.security_board_id from V1_0_1.
-- The boards themselves are untouched. Only the reference to which board was the
-- security board is lost, which is intended.
--
-- Dropping the table removes its primary key, both foreign keys and its index
-- organization_settings_security_board_id_idx. Dropping the column removes
-- organizations_security_board_id_fk and organizations_security_board_id_idx.
-- No other table, view or function references either.

-- =====================================================
-- 1. Drop the Kazan settings table
-- =====================================================

DROP TABLE kazan.organization_settings;

-- =====================================================
-- 2. Drop the leftover organization column
-- =====================================================

ALTER TABLE shrine.organizations DROP COLUMN security_board_id;
