-- Oba Database Schema - Kaya: Add Pack Deleted At
-- V1_2_162__Kaya_Add_Pack_Deleted_At.sql
--
-- An OWNER can now delete a pack that nothing uses any more. Its versions, their files and
-- reviews, and the releases that delivered them stay readable as history, so the pack row is
-- kept and marked deleted instead of removed: kaya.versions.pack_id cascades on delete and
-- kaya.releases.cause_version_id refuses one, so a hard delete would either wipe the history
-- or fail for every pack that was ever released.
--
-- A deleted pack leaves the pack list and can no longer be composed, versioned, required,
-- reparented or chosen as a parent; its name is free again, so the name is unique among the
-- packs that are not deleted only.

-- =====================================================
-- kaya.packs
-- =====================================================

ALTER TABLE kaya.packs ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE kaya.packs DROP CONSTRAINT packs_organization_id_name_uk;

CREATE UNIQUE INDEX packs_organization_id_name_uk ON kaya.packs USING btree (organization_id, name)
    WHERE deleted_at IS NULL;
