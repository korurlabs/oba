-- Oba Database Schema - Kazan: Create Chat Spaces
-- V1_2_290__Kazan_Create_Chat_Spaces.sql
--
-- A chat space collects the channels of an organization for the people named on
-- it and the organization groups assigned to it. Space groups order the channels
-- inside one space. Spaces and space groups are soft-deleted.
--
-- Delete rules:
--   organizations, chat_spaces and organization_groups cascade to the rows that
--   only describe them. Deleting a user removes their space memberships and
--   clears created_by_id.
--   chat_channels.space_id takes no action, so a space row that still holds a
--   channel cannot be removed; deleting an organization removes both together.
--   chat_channels.space_group_id is cleared, which leaves the channel ungrouped.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE kazan.chat_spaces (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    name VARCHAR(80) NOT NULL,
    position INTEGER NOT NULL,
    organization_id UUID NOT NULL,
    created_by_id UUID NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chat_spaces_pk PRIMARY KEY (id),
    CONSTRAINT chat_spaces_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT chat_spaces_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL
);

CREATE TABLE kazan.chat_space_groups (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    name VARCHAR(80) NOT NULL,
    position INTEGER NOT NULL,
    space_id UUID NOT NULL,
    organization_id UUID NOT NULL,
    created_by_id UUID NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chat_space_groups_pk PRIMARY KEY (id),
    CONSTRAINT chat_space_groups_space_id_fk FOREIGN KEY (space_id) REFERENCES kazan.chat_spaces (id) ON DELETE CASCADE,
    CONSTRAINT chat_space_groups_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT chat_space_groups_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL
);

-- People named on a space. created_at is the join time.
CREATE TABLE kazan.chat_space_members (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    space_id UUID NOT NULL,
    user_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chat_space_members_pk PRIMARY KEY (id),
    CONSTRAINT chat_space_members_space_id_user_id_uk UNIQUE (space_id, user_id),
    CONSTRAINT chat_space_members_space_id_fk FOREIGN KEY (space_id) REFERENCES kazan.chat_spaces (id) ON DELETE CASCADE,
    CONSTRAINT chat_space_members_user_id_fk FOREIGN KEY (user_id) REFERENCES shrine.users (id) ON DELETE CASCADE
);

-- Organization groups assigned to a space. created_at is when the group was assigned.
CREATE TABLE kazan.chat_space_organization_groups (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    space_id UUID NOT NULL,
    group_id UUID NOT NULL,
    created_by_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chat_space_organization_groups_pk PRIMARY KEY (id),
    CONSTRAINT chat_space_organization_groups_space_id_group_id_uk UNIQUE (space_id, group_id),
    CONSTRAINT chat_space_organization_groups_space_id_fk FOREIGN KEY (space_id) REFERENCES kazan.chat_spaces (id) ON DELETE CASCADE,
    CONSTRAINT chat_space_organization_groups_group_id_fk FOREIGN KEY (group_id) REFERENCES shrine.organization_groups (id) ON DELETE CASCADE,
    CONSTRAINT chat_space_organization_groups_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL
);

-- =====================================================
-- 2. Alter existing tables
-- =====================================================

-- position has a default so that an insert that does not name it still succeeds.
ALTER TABLE kazan.chat_channels
    ADD COLUMN space_id UUID NULL,
    ADD COLUMN space_group_id UUID NULL,
    ADD COLUMN position INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN topic VARCHAR(250) NULL,
    ADD CONSTRAINT chat_channels_space_id_fk FOREIGN KEY (space_id) REFERENCES kazan.chat_spaces (id),
    ADD CONSTRAINT chat_channels_space_group_id_fk FOREIGN KEY (space_group_id) REFERENCES kazan.chat_space_groups (id) ON DELETE SET NULL;

-- =====================================================
-- 3. Create indexes
-- =====================================================

-- Spaces of an organization in their order (also serves the organization_id foreign key).
CREATE INDEX chat_spaces_organization_id_position_idx ON kazan.chat_spaces (organization_id, position);
CREATE INDEX chat_spaces_created_by_id_idx ON kazan.chat_spaces (created_by_id);
CREATE INDEX chat_space_groups_space_id_idx ON kazan.chat_space_groups (space_id);
CREATE INDEX chat_space_groups_organization_id_idx ON kazan.chat_space_groups (organization_id);
CREATE INDEX chat_space_groups_created_by_id_idx ON kazan.chat_space_groups (created_by_id);
-- The space side of both link tables is served by their unique constraints.
CREATE INDEX chat_space_members_user_id_idx ON kazan.chat_space_members (user_id);
CREATE INDEX chat_space_organization_groups_group_id_idx ON kazan.chat_space_organization_groups (group_id);
CREATE INDEX chat_space_organization_groups_created_by_id_idx ON kazan.chat_space_organization_groups (created_by_id);
CREATE INDEX chat_channels_space_id_idx ON kazan.chat_channels (space_id);
CREATE INDEX chat_channels_space_group_id_idx ON kazan.chat_channels (space_group_id);
