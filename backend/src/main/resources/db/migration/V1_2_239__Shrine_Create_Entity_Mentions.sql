-- Oba Database Schema - Shrine: Create Entity Mentions
-- V1_2_239__Shrine_Create_Entity_Mentions.sql
--
-- An entity mention records that the text of one entity (the source) refers to
-- another entity (the target), so the target can list where it is mentioned.
-- Rows are derived from text, so they are hard deleted and carry no soft-delete
-- column. Only the application writes these columns, through an enum, so there
-- is no non-blank check.
--
-- source_type and target_type are VARCHAR(32) and deliberately do not use a
-- native PostgreSQL enum type: a new mention type must need no migration. For
-- the same reason there is no check on the type values.
--
-- Delete rules (both fire on a hard delete only, because organizations and
-- users are soft-deleted):
--   entity_mentions_organization_id_fk ON DELETE CASCADE: mentions have no
--     meaning without their organization.
--   entity_mentions_created_by_id_fk ON DELETE SET NULL: the mention outlives
--     its author.
--
-- Indexes:
--   entity_mentions_uk: a source mentions a target once. It leads with
--     organization_id, so it also serves the organization foreign key cascade
--     and no separate index is added.
--   entity_mentions_target_idx: the "Mentioned in" lookup loads every mention
--     of one target inside an organization.
--   entity_mentions_created_by_id_idx: a user delete sets created_by_id to
--     null and must not scan the table.

-- =====================================================
-- 1. Create tables
-- =====================================================

-- created_by_id is null when the author has been deleted.
CREATE TABLE shrine.entity_mentions (
    id UUID NOT NULL,
    source_type VARCHAR(32) NOT NULL,
    source_id UUID NOT NULL,
    target_type VARCHAR(32) NOT NULL,
    target_id UUID NOT NULL,
    organization_id UUID NOT NULL,
    created_by_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT entity_mentions_pk PRIMARY KEY (id),
    CONSTRAINT entity_mentions_uk UNIQUE (organization_id, source_type, source_id, target_type, target_id),
    CONSTRAINT entity_mentions_not_self_ck CHECK (NOT (source_type = target_type AND source_id = target_id)),
    CONSTRAINT entity_mentions_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT entity_mentions_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX entity_mentions_target_idx ON shrine.entity_mentions (organization_id, target_type, target_id);
CREATE INDEX entity_mentions_created_by_id_idx ON shrine.entity_mentions (created_by_id);
