-- Oba Database Schema - Kazan Replace Compliance Asset Owner Role
-- V1_2_209__Kazan_Replace_Compliance_Asset_Owner_Role.sql
--
-- ISO/IEC 27001:2022 A.5.9 asks for an inventory of information and other associated
-- assets in which every asset has an owner, and the owner is someone accountable for
-- the asset's protection. A free text role such as "Lead Engineer" names nobody who can
-- be asked, so the owner of a compliance asset becomes a member of the organization:
-- kazan.compliance_assets.owner_id replaces the free text owner_role.
--
-- owner_id stays nullable: a discovered asset has no owner until a review takes it
-- IN_SCOPE. compliance_assets_keyed_ck still requires an owner for every MANUAL and
-- IN_SCOPE asset, now on owner_id.
--
-- Backfill: every asset that has an owner role, retired ones and finds sent back to NEW
-- included, is given the earliest joined ACTIVE, live OWNER of its organization (by
-- membership created_at, then id), the one person who certainly may act for it. An
-- administrator reassigns the owners afterwards. A find never reviewed has no owner role
-- and keeps no owner.
-- When an organization that has owned assets has no such owner the migration fails with a
-- message that names it, rather than invent an owner.
--
-- owner_id has no foreign key to shrine.users, like the owner of a risk (V1_2_202): the
-- application checks that a new owner is an active member, and an asset whose owner left
-- keeps the id until an administrator names another owner.
--
-- Indexes:
--   compliance_assets_organization_id_owner_id_idx serves the assets of an owner within
--     an organization.

-- =====================================================
-- 1. Add columns
-- =====================================================

ALTER TABLE kazan.compliance_assets
    ADD COLUMN owner_id UUID NULL;

-- =====================================================
-- 2. Backfill the owner
-- =====================================================

DO $$
DECLARE
    ownerless_organization_id UUID;
BEGIN
    SELECT a.organization_id INTO ownerless_organization_id
    FROM kazan.compliance_assets a
    WHERE a.owner_role IS NOT NULL
      AND NOT EXISTS (
        SELECT 1 FROM shrine.organization_members m
        WHERE m.organization_id = a.organization_id
          AND m.role = 'OWNER'
          AND m.status = 'ACTIVE'
          AND m.deleted = FALSE)
    LIMIT 1;

    IF ownerless_organization_id IS NOT NULL THEN
        RAISE EXCEPTION 'Organization % has compliance assets but no active OWNER member to own them; make a member OWNER and run the migration again',
            ownerless_organization_id;
    END IF;
END $$;

UPDATE kazan.compliance_assets a
SET owner_id = (
    SELECT m.user_id FROM shrine.organization_members m
    WHERE m.organization_id = a.organization_id
      AND m.role = 'OWNER'
      AND m.status = 'ACTIVE'
      AND m.deleted = FALSE
    ORDER BY m.created_at ASC, m.id ASC
    LIMIT 1)
WHERE a.owner_role IS NOT NULL;

-- =====================================================
-- 3. Replace the owner role
-- =====================================================

ALTER TABLE kazan.compliance_assets
    DROP CONSTRAINT compliance_assets_keyed_ck,
    DROP CONSTRAINT compliance_assets_owner_role_ck,
    DROP COLUMN owner_role,
    ADD CONSTRAINT compliance_assets_keyed_ck CHECK (
        (source <> 'MANUAL' AND discovery_status IS DISTINCT FROM 'IN_SCOPE')
        OR (number IS NOT NULL AND key IS NOT NULL AND owner_id IS NOT NULL
            AND confidentiality IS NOT NULL AND integrity IS NOT NULL AND availability IS NOT NULL));

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX compliance_assets_organization_id_owner_id_idx
    ON kazan.compliance_assets USING btree (organization_id, owner_id);
