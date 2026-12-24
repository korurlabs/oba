-- Oba Database Schema - Shrine: Add NVD CPE Product Import Complete
-- V1_2_295__Shrine_Add_Nvd_Cpe_Product_Import_Complete.sql
--
-- An import reads NVD's changes in windows of at most 120 days and moves
-- cves_modified_through to the end of each window it finished, so a run that
-- stops early resumes there. A CPE whose import stopped before the present has
-- an import time but misses NVD's newer changes, and the device check must not
-- read its CVE list as complete. cves_import_complete is true only when the
-- last window stored ended at the time its run started. Existing rows start
-- false: the next run reads every CPE up to the present and sets it.

-- =====================================================
-- 1. Alter tables
-- =====================================================

ALTER TABLE shrine.nvd_cpe_products
    ADD COLUMN cves_import_complete BOOLEAN NOT NULL DEFAULT FALSE;
