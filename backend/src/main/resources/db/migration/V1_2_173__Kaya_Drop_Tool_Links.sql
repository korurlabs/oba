-- Oba Database Schema - Kaya: Drop Tool Links
-- V1_2_173__Kaya_Drop_Tool_Links.sql
--
-- The links a tool needs (AGENTS.md, .claude/rules) are now derived from .agents/ when a
-- release is composed, so no pack version stores them. The rows are not migrated: the
-- links they held are added to every release that delivers their source.

-- =====================================================
-- kaya.tool_links
-- =====================================================

-- Dropping the table also drops its primary key, unique constraint, foreign keys to
-- shrine.organizations and kaya.versions, and tool_links_organization_id_idx.
DROP TABLE kaya.tool_links;

-- =====================================================
-- toollink_tool_link_name_enum
-- =====================================================

-- Only kaya.tool_links.name used the type.
DROP TYPE toollink_tool_link_name_enum;
