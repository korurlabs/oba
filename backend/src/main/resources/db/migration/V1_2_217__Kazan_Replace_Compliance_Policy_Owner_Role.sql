-- Oba Database Schema - Kazan Replace Compliance Policy Owner Role
-- V1_2_217__Kazan_Replace_Compliance_Policy_Owner_Role.sql
--
-- ISO/IEC 27001:2022 5.2 and A.5.1 expect policies that are owned and reviewed by someone
-- accountable. A free text role such as "CISO" names nobody who can be asked, so the owner
-- of a compliance policy becomes a member of the organization:
-- kazan.compliance_policies.owner_id replaces the free text owner_role.
--
-- Backfill: every policy, soft deleted ones included, is given the earliest joined ACTIVE,
-- live OWNER of its organization (by membership created_at, then id), the one person who
-- certainly may act for it. An administrator reassigns the owners afterwards. The owner is
-- never guessed from the role text.
-- When an organization that has policies has no such owner the migration fails with a
-- message that names it, rather than invent an owner.
--
-- The role text is not lost: where the body does not already mention it (case ignored), it
-- is appended to the body as a last paragraph. A body that would then pass the 100000
-- character limit of compliance_policies_body_ck stops the migration, naming the policy.
-- version and updated_at stay unchanged, since nobody edited the policy.
--
-- owner_id has no foreign key to shrine.users, like the owner of a risk (V1_2_202) and of
-- an asset (V1_2_209): the application checks that a new owner is an active member, and a
-- policy whose owner left keeps the id until an administrator names another owner.
--
-- Indexes:
--   compliance_policies_organization_id_owner_id_idx serves the policies of an owner within
--     an organization.

-- =====================================================
-- 1. Add columns
-- =====================================================

ALTER TABLE kazan.compliance_policies
    ADD COLUMN owner_id UUID NULL;

-- =====================================================
-- 2. Refuse what the backfill cannot do
-- =====================================================

DO $$
DECLARE
    ownerless_organization_id UUID;
    oversized_policy_key VARCHAR(32);
    oversized_organization_id UUID;
BEGIN
    SELECT p.organization_id INTO ownerless_organization_id
    FROM kazan.compliance_policies p
    WHERE NOT EXISTS (
        SELECT 1 FROM shrine.organization_members m
        WHERE m.organization_id = p.organization_id
          AND m.role = 'OWNER'
          AND m.status = 'ACTIVE'
          AND m.deleted = FALSE)
    LIMIT 1;

    IF ownerless_organization_id IS NOT NULL THEN
        RAISE EXCEPTION 'Organization % has compliance policies but no active OWNER member to own them; make a member OWNER and run the migration again',
            ownerless_organization_id;
    END IF;

    SELECT p.key, p.organization_id INTO oversized_policy_key, oversized_organization_id
    FROM kazan.compliance_policies p
    WHERE position(lower(p.owner_role) IN lower(p.body)) = 0
      AND char_length(p.body) + char_length(E'\n\nOwner role before owners were members: ')
          + char_length(p.owner_role) > 100000
    LIMIT 1;

    IF oversized_policy_key IS NOT NULL THEN
        RAISE EXCEPTION 'Policy % of organization % is too long to keep its owner role in its text; shorten the text and run the migration again',
            oversized_policy_key, oversized_organization_id;
    END IF;
END $$;

-- =====================================================
-- 3. Backfill the owner and keep the role text
-- =====================================================

UPDATE kazan.compliance_policies p
SET owner_id = (
    SELECT m.user_id FROM shrine.organization_members m
    WHERE m.organization_id = p.organization_id
      AND m.role = 'OWNER'
      AND m.status = 'ACTIVE'
      AND m.deleted = FALSE
    ORDER BY m.created_at ASC, m.id ASC
    LIMIT 1);

UPDATE kazan.compliance_policies p
SET body = p.body || E'\n\nOwner role before owners were members: ' || p.owner_role
WHERE position(lower(p.owner_role) IN lower(p.body)) = 0;

-- =====================================================
-- 4. Replace the owner role
-- =====================================================

ALTER TABLE kazan.compliance_policies
    ALTER COLUMN owner_id SET NOT NULL,
    DROP CONSTRAINT compliance_policies_owner_role_ck,
    DROP COLUMN owner_role;

-- =====================================================
-- 5. Create indexes
-- =====================================================

CREATE INDEX compliance_policies_organization_id_owner_id_idx
    ON kazan.compliance_policies USING btree (organization_id, owner_id);
