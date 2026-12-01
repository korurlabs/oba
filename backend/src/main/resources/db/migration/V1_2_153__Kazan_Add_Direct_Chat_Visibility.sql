-- Oba Database Schema - Kazan Add Direct Chat Visibility
-- V1_2_153__Kazan_Add_Direct_Chat_Visibility.sql
--
-- A DIRECT channel is a direct message between two people or a group chat:
-- only the users on its member list read it, as for a PRIVATE channel, but it
-- never shows in the channel list, not even to owners and admins, and only
-- its own endpoints (/kazan/chat/direct) manage it.
--
-- The value gets a migration of its own: PostgreSQL cannot use a new enum value
-- in the transaction that adds it, so the columns and checks that name it come
-- in the next migration.

ALTER TYPE kazan_chat_channel_visibility_enum ADD VALUE IF NOT EXISTS 'DIRECT';
