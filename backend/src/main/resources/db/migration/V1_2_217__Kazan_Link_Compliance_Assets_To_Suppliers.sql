-- Oba Database Schema - Kazan Link Compliance Assets To Suppliers
-- V1_2_217__Kazan_Link_Compliance_Assets_To_Suppliers.sql
--
-- ISO/IEC 27001:2022 A.5.19 to A.5.22 ask for a list of the suppliers and the services
-- they provide. Otak already keeps the suppliers of an organization as relations of type
-- SUPPLIER, so a compliance asset names the one that provides it instead of keeping its
-- own supplier text: kazan.compliance_assets.supplier_id points at otak.relations.
--
-- supplier_id is optional for every category: an asset of the organization's own needs
-- none. No backfill: assets kept no supplier text before, so there is nothing to carry.
--
-- The foreign key is composite with organization_id, so an asset links only a relation of
-- its own organization. It clears only supplier_id when Otak deletes the relation
-- (ON DELETE SET NULL (supplier_id)), so the asset stays and Otak never needs to know about
-- Kazan. The database does not check the relation's type: a relation can change type after
-- it was linked, so the application checks that a write names a SUPPLIER.
--
-- Indexes:
--   compliance_assets_organization_id_supplier_id_idx serves the assets of a supplier
--     within an organization, and the foreign key's lookups when a relation is deleted.

-- =====================================================
-- 1. Add columns
-- =====================================================

ALTER TABLE kazan.compliance_assets
    ADD COLUMN supplier_id UUID NULL;

-- =====================================================
-- 2. Add constraints
-- =====================================================

ALTER TABLE kazan.compliance_assets
    ADD CONSTRAINT compliance_assets_supplier_id_organization_id_fk
        FOREIGN KEY (supplier_id, organization_id) REFERENCES otak.relations (id, organization_id)
        ON DELETE SET NULL (supplier_id);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX compliance_assets_organization_id_supplier_id_idx
    ON kazan.compliance_assets USING btree (organization_id, supplier_id);
