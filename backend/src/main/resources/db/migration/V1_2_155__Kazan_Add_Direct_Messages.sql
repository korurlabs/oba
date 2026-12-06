-- Oba Database Schema - Kazan Add Direct Messages
-- V1_2_155__Kazan_Add_Direct_Messages.sql
--
-- Direct messages and group chats are chat channels with the DIRECT
-- visibility, so messages, files, reactions, pins, read positions, unread
-- counts and realtime work for them as for any channel. Their member list is
-- kazan.chat_channel_members, and created_by_id is the owner of a group, who
-- alone adds, removes and renames, and deletes the group.
--
-- kazan.chat_channels:
--   direct_kind  ONE_TO_ONE or GROUP for a DIRECT channel; NULL for any other.
--   direct_key   the two user IDs of a ONE_TO_ONE channel, sorted and joined by
--                a colon, so one pair has one conversation per organization;
--                NULL for every other channel.
--
-- kazan.chat_messages:
--   system_event     what a system message of a group records (created,
--                    members added, a member removed or left, renamed, owner
--                    changed); NULL for every message a person wrote. A
--                    system message never counts as unread and sends no push.
--   system_user_ids  the users a system message is about: those added, the
--                    one removed or who left, the new owner. Empty otherwise.
--   forwarded        the author forwarded the message from another
--                    conversation. It names neither the original author nor
--                    the original conversation, so forwarding tells nobody.
--
-- Checks:
--   chat_channels_direct_kind_ck  a DIRECT channel has a kind, no other does.
--   chat_channels_direct_key_ck   only a ONE_TO_ONE channel has a key, and it
--                                 always has one.
--   chat_messages_system_event_ck a system message lives in the channel
--                                 itself and carries no daily update or share.
--
-- Indexes:
--   chat_channels_direct_key_uk   one live conversation per pair and
--       organization; the conflict target that makes opening a direct message
--       idempotent.

-- =====================================================
-- 1. Create types
-- =====================================================

CREATE TYPE kazan_chat_direct_kind_enum AS ENUM ('ONE_TO_ONE', 'GROUP');

CREATE TYPE kazan_chat_system_event_enum AS ENUM (
    'GROUP_CREATED', 'MEMBERS_ADDED', 'MEMBER_REMOVED', 'MEMBER_LEFT', 'GROUP_RENAMED', 'OWNER_CHANGED'
);

-- =====================================================
-- 2. Alter tables
-- =====================================================

ALTER TABLE kazan.chat_channels
    ADD COLUMN direct_kind kazan_chat_direct_kind_enum NULL,
    ADD COLUMN direct_key VARCHAR(80) NULL,
    ADD CONSTRAINT chat_channels_direct_kind_ck CHECK ((visibility = 'DIRECT') = (direct_kind IS NOT NULL)),
    ADD CONSTRAINT chat_channels_direct_key_ck
        CHECK ((direct_kind IS NOT DISTINCT FROM 'ONE_TO_ONE') = (direct_key IS NOT NULL));

ALTER TABLE kazan.chat_messages
    ADD COLUMN system_event kazan_chat_system_event_enum NULL,
    ADD COLUMN system_user_ids UUID[] NOT NULL DEFAULT '{}',
    ADD COLUMN forwarded BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT chat_messages_system_event_ck CHECK (
        system_event IS NULL
        OR (thread_id IS NULL AND daily_update_id IS NULL AND pull_request_share_id IS NULL)
    );

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX chat_channels_direct_key_uk
    ON kazan.chat_channels (organization_id, direct_key)
    WHERE deleted = FALSE AND direct_key IS NOT NULL;
