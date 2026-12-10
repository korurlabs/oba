-- Oba Database Schema - Kazan Replace Compliance Risk Owner Role
-- V1_2_202__Kazan_Replace_Compliance_Risk_Owner_Role.sql
--
-- ISO/IEC 27001:2022 6.1.2 c) 2) asks for risk owners, and 6.1.3 f) for their approval
-- of the treatment plan and their acceptance of the residual risk. An owner who
-- approves must be someone who can approve, so the owner of a compliance risk becomes
-- a member of the organization: kazan.compliance_risks.owner_id replaces the free text
-- owner_role. The positions the register shows next to the owner (such as CISO) are
-- read from the owner's membership (shrine.organization_member_positions, V1_2_201).
--
-- Backfill: every existing risk, soft deleted ones included, is given the earliest
-- joined ACTIVE, live OWNER of its organization (by membership created_at, then id),
-- the one person who certainly may act for it. An administrator reassigns the owners
-- afterwards. When an organization that has risks has no such owner the migration
-- fails with a message that names it, rather than invent an owner.
--
-- owner_id has no foreign key to shrine.users, like the reviewers of a review
-- (V1_2_200): the column is NOT NULL, so a key could neither clear it nor let the
-- user be deleted. The application checks that a new owner is an active member, and
-- a risk whose owner left keeps the id until an administrator names another owner.
--
-- Indexes:
--   compliance_risks_organization_id_owner_id_idx serves the ownerId filter of the
--     register.

-- =====================================================
-- 1. Add columns
-- =====================================================

ALTER TABLE kazan.compliance_risks
    ADD COLUMN owner_id UUID NULL;

-- =====================================================
-- 2. Backfill the owner
-- =====================================================

DO $$
DECLARE
    ownerless_organization_id UUID;
BEGIN
    SELECT r.organization_id INTO ownerless_organization_id
    FROM kazan.compliance_risks r
    WHERE NOT EXISTS (
        SELECT 1 FROM shrine.organization_members m
        WHERE m.organization_id = r.organization_id
          AND m.role = 'OWNER'
          AND m.status = 'ACTIVE'
          AND m.deleted = FALSE)
    LIMIT 1;

    IF ownerless_organization_id IS NOT NULL THEN
        RAISE EXCEPTION 'Organization % has compliance risks but no active OWNER member to own them; make a member OWNER and run the migration again',
            ownerless_organization_id;
    END IF;
END $$;

UPDATE kazan.compliance_risks r
SET owner_id = (
    SELECT m.user_id FROM shrine.organization_members m
    WHERE m.organization_id = r.organization_id
      AND m.role = 'OWNER'
      AND m.status = 'ACTIVE'
      AND m.deleted = FALSE
    ORDER BY m.created_at ASC, m.id ASC
    LIMIT 1);

ALTER TABLE kazan.compliance_risks
    ALTER COLUMN owner_id SET NOT NULL;

-- =====================================================
-- 3. Drop the owner role
-- =====================================================

ALTER TABLE kazan.compliance_risks
    DROP CONSTRAINT compliance_risks_owner_role_ck,
    DROP COLUMN owner_role;

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX compliance_risks_organization_id_owner_id_idx
    ON kazan.compliance_risks USING btree (organization_id, owner_id);
