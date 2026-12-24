-- Oba Database Schema - Kazan Refuse Private Chat Channels
-- V1_2_291_1__Kazan_Refuse_Private_Chat_Channels.sql
--
-- V1_2_291 converted every PRIVATE channel, and the application no longer
-- writes the value, so a check now refuses it. PostgreSQL cannot drop an enum
-- value, so kazan_chat_channel_visibility_enum keeps PRIVATE and this check is
-- what keeps it out of chat_channels. The file may run again without changing
-- anything.

-- =====================================================
-- 1. Refuse PRIVATE
-- =====================================================

ALTER TABLE kazan.chat_channels
    DROP CONSTRAINT IF EXISTS chat_channels_visibility_ck,
    ADD CONSTRAINT chat_channels_visibility_ck CHECK (visibility <> 'PRIVATE');
