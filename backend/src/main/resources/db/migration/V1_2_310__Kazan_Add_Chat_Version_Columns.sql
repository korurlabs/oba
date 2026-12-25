-- Oba Database Schema - Kazan: Add Chat Version Columns
-- V1_2_310__Kazan_Add_Chat_Version_Columns.sql
--
-- Optimistic locking counters for kazan.chat_spaces, kazan.chat_space_groups and
-- kazan.chat_channels. An update names the version the client read and is refused
-- when the stored one differs, so an admin who edits a space, a group or a channel
-- from an old copy cannot silently overwrite another admin's newer change. Existing
-- rows start at 0, like the other version columns, and inserts that leave the column
-- out get 0 from the default.

ALTER TABLE kazan.chat_spaces
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE kazan.chat_space_groups
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE kazan.chat_channels
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
