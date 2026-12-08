-- Oba Database Schema - Kazan: Add Storage Blob Backup System
-- V1_2_186__Kazan_Add_Storage_Blob_System.sql
--
-- kazan_backup_system_enum gains AZURE_STORAGE_BLOB: the blob service of an Azure storage
-- account, backed up as a blob backup instance of an Azure Backup vault. A value is named
-- after the protected resource as Azure names it, never after the vault that backs it up.
--
-- The value is added alone in this migration because PostgreSQL refuses to use a new enum
-- value in the transaction that adds it. The next migration may then use it.
--
-- Delete rules and indexes: none, no table changes.

ALTER TYPE kazan_backup_system_enum ADD VALUE IF NOT EXISTS 'AZURE_STORAGE_BLOB';
