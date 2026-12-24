-- Oba Database Schema - Kazan Convert Private Chat Channels
-- V1_2_291__Kazan_Convert_Private_Chat_Channels.sql
--
-- Channels are no longer public or private: a channel is read by the readers of
-- the place it is in, and a closed conversation is a group chat. PostgreSQL
-- cannot drop an enum value, so kazan_chat_channel_visibility_enum keeps
-- PRIVATE and chat_channels_visibility_ck refuses it. The file may run again
-- over its own result without changing anything.
--
--   1. A PRIVATE text channel, soft-deleted ones included, becomes a group chat
--      (DIRECT, GROUP, no direct_key). Name, slug, members, messages, threads
--      and read states stay, so its members read what they read before and
--      nobody else gains access. created_by_id is the owner of a group, so a
--      creator who is not on the member list is replaced by the earliest member.
--      A channel without members has nobody to own it and keeps its creator.
--      The group keeps every member, also below or above the size a new group
--      may have: that limit is an application rule, not a constraint.
--   2. A PRIVATE voice channel holds no messages, so it is soft-deleted and its
--      connected-participant rows, which have no audit value, are removed.
--   3. A PUBLIC channel has no member list, so member rows of PUBLIC channels
--      are removed. This follows step 2, which makes the voice channels PUBLIC.

-- =====================================================
-- 1. Private text channels become group chats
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

-- =====================================================
-- 2. Private voice channels are removed
-- =====================================================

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

-- =====================================================
-- 3. Public channels have no member rows
-- =====================================================

DELETE FROM kazan.chat_channel_members m
USING kazan.chat_channels c
WHERE c.id = m.channel_id
  AND c.visibility = 'PUBLIC';

-- =====================================================
-- 4. Refuse PRIVATE
-- =====================================================

ALTER TABLE kazan.chat_channels
    DROP CONSTRAINT IF EXISTS chat_channels_visibility_ck,
    ADD CONSTRAINT chat_channels_visibility_ck CHECK (visibility <> 'PRIVATE');
