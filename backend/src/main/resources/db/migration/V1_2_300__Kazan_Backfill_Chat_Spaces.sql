-- Oba Database Schema - Kazan Backfill Chat Spaces
-- V1_2_300__Kazan_Backfill_Chat_Spaces.sql
--
-- Data only. Gives every organization a chat space that holds its existing
-- channels, so the members who read a public channel today still read it. No
-- space groups are created. A rerun changes nothing.
--
--   1. An organization without a live space gets one, named after it. Its
--      EVERYONE group is assigned, dated at the organization's creation so
--      unread counting starts where it does today. The EVERYONE group does not
--      reach agents, so every agent that is a member is named on the space,
--      dated at its membership. An organization that already has a space is
--      left as it is, so an unassigned group or a removed agent stays removed.
--   2. Every channel without a space that is neither a direct conversation nor
--      a purpose channel, soft-deleted ones included, goes into the first live
--      space of its organization, in no space group, in creation order after
--      the ungrouped channels that space already holds. Purpose channels are
--      read by every member and keep no space.

-- =====================================================
-- 1. Default spaces and their readers
-- =====================================================

WITH new_spaces AS (
    INSERT INTO kazan.chat_spaces (name, position, organization_id)
    SELECT LEFT(o.name, 80), 0, o.id
    FROM shrine.organizations o
    WHERE NOT EXISTS (SELECT 1 FROM kazan.chat_spaces s
                      WHERE s.organization_id = o.id AND s.deleted = FALSE)
    RETURNING id, organization_id
), everyone_links AS (
    INSERT INTO kazan.chat_space_organization_groups (space_id, group_id, created_at)
    SELECT s.id, g.id, o.created_at
    FROM new_spaces s
    JOIN shrine.organizations o ON o.id = s.organization_id
    JOIN shrine.organization_groups g
      ON g.organization_id = s.organization_id AND g.type = 'EVERYONE' AND g.deleted = FALSE
    ON CONFLICT DO NOTHING
)
INSERT INTO kazan.chat_space_members (space_id, user_id, created_at)
SELECT s.id, om.user_id, om.created_at
FROM new_spaces s
JOIN shrine.organization_members om ON om.organization_id = s.organization_id AND om.deleted = FALSE
JOIN shrine.users u ON u.id = om.user_id AND u.kind = 'AGENT'
ON CONFLICT DO NOTHING;

-- =====================================================
-- 2. Existing channels move into the space
-- =====================================================

WITH default_spaces AS (
    SELECT DISTINCT ON (s.organization_id) s.organization_id, s.id
    FROM kazan.chat_spaces s
    WHERE s.deleted = FALSE
    ORDER BY s.organization_id, s.position, s.created_at, s.id
), unplaced AS (
    SELECT c.id, c.organization_id,
           row_number() OVER (PARTITION BY c.organization_id ORDER BY c.created_at, c.id) AS position
    FROM kazan.chat_channels c
    WHERE c.space_id IS NULL
      AND c.visibility <> 'DIRECT'
      AND c.purpose = 'GENERAL'
)
UPDATE kazan.chat_channels c
SET space_id = d.id,
    position = u.position + COALESCE((SELECT max(p.position) FROM kazan.chat_channels p
                                      WHERE p.space_id = d.id AND p.space_group_id IS NULL), 0),
    updated_at = CURRENT_TIMESTAMP
FROM unplaced u
JOIN default_spaces d ON d.organization_id = u.organization_id
WHERE c.id = u.id;
