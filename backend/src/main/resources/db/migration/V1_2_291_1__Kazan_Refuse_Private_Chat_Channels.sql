-- Oba Database Schema - Kazan Refuse Private Chat Channels
-- V1_2_291_1__Kazan_Refuse_Private_Chat_Channels.sql
--
-- The application no longer writes PRIVATE, so a check now refuses it.
-- PostgreSQL cannot drop an enum value, so kazan_chat_channel_visibility_enum
-- keeps PRIVATE and this check is what keeps it out of chat_channels. A pod of
-- the previous release may still have stored a PRIVATE channel after V1_2_291
-- ran, so step 1 first converts those with the statements of V1_2_291 (see the
-- reasons there) and the check cannot fail on them. The file may run again
-- without changing anything.

-- =====================================================
-- 1. Convert PRIVATE channels stored since V1_2_291
-- =====================================================

UPDATE kazan.chat_channels c
SET visibility = 'DIRECT',
    direct_kind = 'GROUP',
    direct_key = NULL,
    created_by_id = CASE
        WHEN EXISTS (SELECT 1 FROM kazan.chat_channel_members m
                     WHERE m.channel_id = c.id AND m.user_id = c.created_by_id)
            THEN c.created_by_id
        ELSE COALESCE((SELECT m.user_id FROM kazan.chat_channel_members m
                       WHERE m.channel_id = c.id
                       ORDER BY m.created_at, m.id
                       LIMIT 1), c.created_by_id)
    END,
    updated_at = CURRENT_TIMESTAMP
WHERE c.visibility = 'PRIVATE'
  AND c.type = 'TEXT';

DELETE FROM kazan.chat_voice_participants p
USING kazan.chat_channels c
WHERE c.id = p.channel_id
  AND c.visibility = 'PRIVATE'
  AND c.type = 'VOICE';

UPDATE kazan.chat_channels
SET deleted = TRUE,
    visibility = 'PUBLIC',
    updated_at = CURRENT_TIMESTAMP
WHERE visibility = 'PRIVATE'
  AND type = 'VOICE';

DELETE FROM kazan.chat_channel_members m
USING kazan.chat_channels c
WHERE c.id = m.channel_id
  AND c.visibility = 'PUBLIC';

-- =====================================================
-- 2. Refuse PRIVATE
-- =====================================================

ALTER TABLE kazan.chat_channels
    DROP CONSTRAINT IF EXISTS chat_channels_visibility_ck,
    ADD CONSTRAINT chat_channels_visibility_ck CHECK (visibility <> 'PRIVATE');
