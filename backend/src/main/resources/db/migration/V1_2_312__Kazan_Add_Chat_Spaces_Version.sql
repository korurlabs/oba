-- Oba Database Schema - Kazan: Add Chat Spaces Version
-- V1_2_312__Kazan_Add_Chat_Spaces_Version.sql
--
-- Optimistic locking counter for kazan.chat_spaces. Every space update names the
-- version the client read and is refused when the stored one differs, so an admin
-- who renames a space from an old copy cannot silently overwrite another admin's
-- newer name. Existing rows start at 0, like the other version columns.

ALTER TABLE kazan.chat_spaces
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
