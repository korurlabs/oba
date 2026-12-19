-- Oba Database Schema - Kazan Add Voice Channels
-- V1_2_219__Kazan_Add_Voice_Channels.sql
--
-- A voice channel is a chat channel of the new type VOICE. People talk in it
-- through a LiveKit room; the media never touches the backend, which keeps only
-- a copy of who is connected, so the sidebar can show it to every reader.
--
-- kazan.chat_channels:
--   chat_channels_purpose_ck already refuses a VOICE channel with a purpose other
--   than GENERAL (it needs TEXT and PUBLIC), so it is not changed here.
--
-- kazan.chat_voice_participants:
--   One row per live connection, written from LiveKit webhooks and corrected by
--   reconciliation. The row mirrors a connection and has no audit value, so it
--   is hard-deleted, not soft-deleted. participant_sid is the LiveKit session of
--   the connection: a user who joins again gets a new sid, and a late "left"
--   event of an old sid must not remove the new row.
--
-- Delete rules:
--   channel_id: CASCADE, which fires only on a hard delete of the channel. Chat
--       channels are soft-deleted, so the application deletes a channel's
--       participant rows itself when it deletes the channel.
--   organization_id: the rows go with the organization (CASCADE), as chat channels.
--   user_id: the rows go with the user (CASCADE), a deleted user is in no call.
--
-- Indexes:
--   chat_voice_participants_channel_id_user_id_uk  a user is in a channel once;
--       its leading column also serves the channel_id foreign key and the
--       participant list of one channel.
--   chat_voice_participants_organization_id_idx  the participant list of every
--       voice channel of an organization, and the organization_id foreign key.
--   chat_voice_participants_user_id_idx  the user_id foreign key, for the CASCADE
--       on user delete and the removal of a user who lost access to a channel.
--
-- The new enum value is not used in this file, so it can be added in the same
-- transaction as the table.

-- =====================================================
-- 1. Alter types
-- =====================================================

ALTER TYPE kazan_chat_channel_type_enum ADD VALUE IF NOT EXISTS 'VOICE';

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kazan.chat_voice_participants (
    id UUID NOT NULL,
    participant_sid VARCHAR(64) NOT NULL,
    joined_at TIMESTAMP WITH TIME ZONE NOT NULL,
    channel_id UUID NOT NULL,
    organization_id UUID NOT NULL,
    user_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chat_voice_participants_pk PRIMARY KEY (id),
    CONSTRAINT chat_voice_participants_channel_id_user_id_uk UNIQUE (channel_id, user_id),
    CONSTRAINT chat_voice_participants_channel_id_fk FOREIGN KEY (channel_id) REFERENCES kazan.chat_channels (id) ON DELETE CASCADE,
    CONSTRAINT chat_voice_participants_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT chat_voice_participants_user_id_fk FOREIGN KEY (user_id) REFERENCES shrine.users (id) ON DELETE CASCADE
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX chat_voice_participants_organization_id_idx ON kazan.chat_voice_participants (organization_id);
CREATE INDEX chat_voice_participants_user_id_idx ON kazan.chat_voice_participants (user_id);
