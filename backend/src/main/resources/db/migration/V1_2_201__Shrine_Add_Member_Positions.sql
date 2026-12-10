-- Oba Database Schema - Shrine Add Member Positions
-- V1_2_201__Shrine_Add_Member_Positions.sql
--
-- Adds shrine.organization_member_positions: the positions a person holds in one
-- organization, such as CISO or INTERNAL_AUDITOR, set by an administrator of that
-- organization. A person may hold several positions at once, so they are rows of
-- their own, one per position, taken from a fixed list.
--
-- Kazan shows them next to the owner of a compliance risk, so the register names a
-- person and the positions that person holds, and a change shows on every risk the
-- person owns at once. ISO/IEC 27001 9.2 asks that internal auditors are objective
-- and impartial, so a member who holds INTERNAL_AUDITOR may not own a risk nor
-- approve its treatment; the application checks that against these rows.
--
-- The positions belong to the membership and not to the user, for the same reason
-- as github_login (V1_2_146): anyone can create an organization, so what its
-- administrator states counts in that organization only, and one person can hold
-- different positions in different organizations.
--
-- No row means no position was set.
--
-- Delete rules:
--   organization_member_positions_member_id_fk ON DELETE CASCADE: the positions of a
--     membership go with its row. Memberships are soft deleted, so only an
--     organization delete removes one.
--
-- Indexes:
--   The primary key leads with member_id and serves that foreign key.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_organization_member_position_enum AS ENUM ('CEO', 'CTO', 'COO', 'CFO', 'CISO', 'DPO', 'INTERNAL_AUDITOR', 'ENGINEERING_MANAGER', 'SOFTWARE_ENGINEER', 'DEVOPS_ENGINEER', 'SECURITY_ENGINEER', 'PRODUCT_MANAGER', 'DESIGNER', 'SALES_MANAGER', 'HR_MANAGER', 'OFFICE_MANAGER', 'CONSULTANT');

-- =====================================================
-- 2. Create tables
-- =====================================================

-- The positions a member holds in the organization of the membership.
CREATE TABLE shrine.organization_member_positions (
    member_id UUID NOT NULL,
    position shrine_organization_member_position_enum NOT NULL,
    CONSTRAINT organization_member_positions_pk PRIMARY KEY (member_id, position),
    CONSTRAINT organization_member_positions_member_id_fk FOREIGN KEY (member_id) REFERENCES shrine.organization_members (id) ON DELETE CASCADE
);
