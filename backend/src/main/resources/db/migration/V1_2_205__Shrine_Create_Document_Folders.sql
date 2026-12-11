-- Oba Database Schema - Shrine: Create Document Folders
-- V1_2_205__Shrine_Create_Document_Folders.sql
--
-- Documents can be grouped in folders. A folder belongs to one organization and
-- may sit inside another folder of the same organization; a null parent_id is a
-- folder at the root level. A document may sit in one folder; a null folder_id
-- is the root, so every existing document stays at the root.
--
-- Delete rules:
--   document_folders_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its folders.
--   document_folders_parent_id_organization_id_fk NO ACTION: deleting a folder
--     that still has subfolders is refused at the end of the statement, while an
--     organization delete removes the whole tree in one statement and succeeds.
--   documents_folder_id_organization_id_fk NO ACTION: deleting a folder that
--     still holds documents is refused, while an organization delete removes
--     folders and documents in one statement and succeeds.
--
-- Both composite foreign keys carry organization_id, so a folder can only have
-- a parent, and a document can only sit in a folder, of the same organization.
-- With a null parent_id or folder_id the composite key is not checked (MATCH
-- SIMPLE), which is the root level.
--
-- Indexes:
--   document_folders_organization_id_parent_id_name_uk keeps sibling names
--     unique ignoring case; NULLS NOT DISTINCT makes the root level one group of
--     siblings. It serves lookups by organization.
--   document_folders_parent_id_idx serves the parent foreign key, the children
--     of a folder and the subfolder check on delete.
--   documents_folder_id_idx serves the folder foreign key, the documents of a
--     folder and the emptiness check on delete.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.document_folders (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    parent_id UUID,
    name VARCHAR(100) NOT NULL,
    created_by_id UUID NOT NULL,
    updated_by_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT document_folders_pk PRIMARY KEY (id),
    CONSTRAINT document_folders_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT document_folders_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT document_folders_parent_id_organization_id_fk FOREIGN KEY (parent_id, organization_id) REFERENCES shrine.document_folders(id, organization_id) ON DELETE NO ACTION,
    CONSTRAINT document_folders_name_check CHECK (name = btrim(name) AND name <> '')
);

-- =====================================================
-- 2. Alter tables
-- =====================================================

ALTER TABLE shrine.documents ADD COLUMN folder_id UUID;
ALTER TABLE shrine.documents ADD CONSTRAINT documents_folder_id_organization_id_fk FOREIGN KEY (folder_id, organization_id) REFERENCES shrine.document_folders(id, organization_id) ON DELETE NO ACTION;

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX document_folders_organization_id_parent_id_name_uk ON shrine.document_folders USING btree (organization_id, parent_id, lower(name)) NULLS NOT DISTINCT;
CREATE INDEX document_folders_parent_id_idx ON shrine.document_folders USING btree (parent_id);
CREATE INDEX documents_folder_id_idx ON shrine.documents USING btree (folder_id);
