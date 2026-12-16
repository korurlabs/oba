-- Oba Database Schema - Shrine: Widen Document Folder Names
-- V1_2_208__Shrine_Widen_Document_Folder_Names.sql
--
-- SharePoint folder names go up to 255 characters, so document_folders.name is
-- widened from 100 to 255 and copied folders keep their names unchanged.
-- Widening a VARCHAR needs no table rewrite, and the sibling name unique index
-- on lower(name) stays valid.

-- =====================================================
-- 1. Alter tables
-- =====================================================

ALTER TABLE shrine.document_folders ALTER COLUMN name TYPE VARCHAR(255);
