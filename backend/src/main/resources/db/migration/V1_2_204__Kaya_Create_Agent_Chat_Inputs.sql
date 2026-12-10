-- Oba Database Schema - Kaya: Create Agent Chat Inputs
-- V1_2_204__Kaya_Create_Agent_Chat_Inputs.sql
--
-- A person who can open a ticket may reply in its agent's thread in the Updates
-- channel and ask something of the agent's next plan of that ticket. Kazan keeps
-- each such reply here, one row per chat message, and every later PLAN run of the
-- ticket reads the newest ones in its brief. A BUILD or FIX run never reads them:
-- input reaches code only inside a plan an ADMIN or OWNER approved.
--
-- author_name is the display name the brief shows, copied when the input is kept.
-- text is at most 2000 characters, the length of a chat message.
--
-- ticket_id and chat_message_id hold the ID of a Kazan row as a plain UUID,
-- without a foreign key, like every other ID a Kaya table keeps of a Kazan row.
-- chat_message_id is unique, so one chat message is kept once; when the message is
-- edited or deleted, Kazan deletes its row, so the brief never serves text the
-- thread no longer shows.
--
-- Delete rules:
--   organization_id ON DELETE CASCADE: deleting an organization deletes its inputs.
--   author_user_id ON DELETE CASCADE: an input never outlives its author.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE kaya.agent_chat_inputs (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    author_name TEXT NOT NULL,
    text VARCHAR(2000) NOT NULL,
    organization_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    author_user_id UUID NOT NULL,
    chat_message_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT agent_chat_inputs_pk PRIMARY KEY (id),
    CONSTRAINT agent_chat_inputs_chat_message_id_uk UNIQUE (chat_message_id),
    CONSTRAINT agent_chat_inputs_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT agent_chat_inputs_author_user_id_fk FOREIGN KEY (author_user_id) REFERENCES shrine.users(id) ON DELETE CASCADE
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

-- The brief reads a ticket's newest inputs.
CREATE INDEX agent_chat_inputs_ticket_id_created_at_idx ON kaya.agent_chat_inputs (ticket_id, created_at);
CREATE INDEX agent_chat_inputs_organization_id_idx ON kaya.agent_chat_inputs (organization_id);
CREATE INDEX agent_chat_inputs_author_user_id_idx ON kaya.agent_chat_inputs (author_user_id);
