-- Database Schema - Kazan Add Version To Tickets
-- V1_2_237__Kazan_Add_Ticket_Version.sql
--
-- Optimistic locking counter for kazan.tickets. A ticket update sends the whole ticket with the
-- version it read, and a write against an older version is refused, so two writers that load the
-- same ticket no longer overwrite each other silently. Existing rows start at 0, the same start
-- value as kaizen.sprints.version.
--
-- No index: the column is only read and written with the row, never filtered or sorted on.

ALTER TABLE kazan.tickets
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
