-- Oba Database Schema - Kazan Require Chat Channel Space
-- V1_2_304__Kazan_Require_Chat_Channel_Space.sql
--
-- space_id stays nullable: direct conversations and purpose channels have no
-- space. Every other channel, soft-deleted ones included, must have one, and
-- only a channel in a space can be in a space group. That the group belongs to
-- the channel's space is an application rule. The file may run again.
--
-- Organizations and channels created after V1_2_300 ran, by an application
-- that did not yet place them, would fail the check. So before it is added:
--
--   1. An organization without a live space gets one exactly as in V1_2_300:
--      named after it, its EVERYONE group assigned and its agents named.
--   2. Every channel that is neither a direct conversation nor a purpose
--      channel and still has no space goes to the end of its organization's
--      first live space, in creation order, after the channels already there.

-- =====================================================
-- 1. Default spaces for organizations still without one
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
-- 2. Channels still without a space go to the end of it
-- =====================================================

WITH default_spaces AS (
    SELECT DISTINCT ON (s.organization_id) s.organization_id, s.id
    FROM kazan.chat_spaces s
    WHERE s.deleted = FALSE
    ORDER BY s.organization_id, s.position, s.created_at, s.id
), last_positions AS (
    SELECT d.id AS space_id, COALESCE(MAX(c.position), 0) AS position
    FROM default_spaces d
    LEFT JOIN kazan.chat_channels c ON c.space_id = d.id
    GROUP BY d.id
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
    position = l.position + u.position,
    updated_at = CURRENT_TIMESTAMP
FROM unplaced u
JOIN default_spaces d ON d.organization_id = u.organization_id
JOIN last_positions l ON l.space_id = d.id
WHERE c.id = u.id;

-- =====================================================
-- 3. The space rules
-- =====================================================

ALTER TABLE kazan.chat_channels
    DROP CONSTRAINT IF EXISTS chat_channels_space_ck,
    ADD CONSTRAINT chat_channels_space_ck
        CHECK ((space_id IS NOT NULL) = (visibility <> 'DIRECT' AND purpose = 'GENERAL')),
    DROP CONSTRAINT IF EXISTS chat_channels_space_group_ck,
    ADD CONSTRAINT chat_channels_space_group_ck
        CHECK (space_group_id IS NULL OR space_id IS NOT NULL);
