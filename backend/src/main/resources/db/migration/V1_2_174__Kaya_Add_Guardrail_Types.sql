-- Oba Database Schema - Kaya: Add Guardrail Types
-- V1_2_174__Kaya_Add_Guardrail_Types.sql
--
-- A guardrail is now one of two stored, tool-neutral types: PERMISSION (a decision on
-- patterns of one guard type: COMMAND, FILE or DOMAIN) or HOOK (an event, a matcher and a
-- script). The table must be empty: a stored list in Claude's spelling has no single guard
-- type, and a guardrail without deny patterns is a plain rule that belongs in
-- .agents/rules/. Move or delete every guardrail row before this migration runs.

-- =====================================================
-- Enum types
-- =====================================================

CREATE TYPE guardrail_guardrail_type_enum AS ENUM ('PERMISSION', 'HOOK');
CREATE TYPE guardrail_permission_guard_type_enum AS ENUM ('COMMAND', 'FILE', 'DOMAIN');
CREATE TYPE guardrail_guardrail_decision_enum AS ENUM ('ALLOW', 'ASK', 'DENY');
CREATE TYPE guardrail_guardrail_hook_event_enum AS ENUM (
    'PRE_TOOL_USE', 'POST_TOOL_USE', 'PERMISSION_REQUEST', 'USER_PROMPT_SUBMIT',
    'SESSION_START', 'SESSION_END', 'STOP', 'SUBAGENT_START', 'SUBAGENT_STOP',
    'PRE_COMPACT', 'POST_COMPACT'
);

-- =====================================================
-- Guard: the table must be empty
-- =====================================================

-- Fails the whole migration, so no stored row is left without a type and a guard type.
DO $$
DECLARE
    row_count INTEGER;
BEGIN
    SELECT count(*) INTO row_count FROM kaya.guardrails;
    IF row_count > 0 THEN
        RAISE EXCEPTION 'kaya.guardrails holds % row(s); move each INSTRUCT guardrail to .agents/rules/ and delete the rest (a stored Claude-spelled list has no single guard type) before this migration', row_count;
    END IF;
END
$$;

-- =====================================================
-- kaya.guardrails: new columns
-- =====================================================

ALTER TABLE kaya.guardrails
    ADD COLUMN type guardrail_guardrail_type_enum,
    ADD COLUMN guard_type guardrail_permission_guard_type_enum,
    ADD COLUMN decision guardrail_guardrail_decision_enum,
    ADD COLUMN event guardrail_guardrail_hook_event_enum,
    ADD COLUMN matcher VARCHAR(200),
    ADD COLUMN script VARCHAR(500);

ALTER TABLE kaya.guardrails ALTER COLUMN type SET NOT NULL;

-- =====================================================
-- kaya.guardrails: deny becomes patterns
-- =====================================================

ALTER TABLE kaya.guardrails RENAME COLUMN deny TO patterns;
ALTER TABLE kaya.guardrails RENAME CONSTRAINT guardrails_deny_ck TO guardrails_patterns_ck;

-- =====================================================
-- kaya.guardrails: fields that belong to each type
-- =====================================================

ALTER TABLE kaya.guardrails ADD CONSTRAINT guardrails_type_fields_ck CHECK (
    (type = 'PERMISSION'
        AND guard_type IS NOT NULL
        AND decision IS NOT NULL
        AND jsonb_array_length(patterns) BETWEEN 1 AND 20
        AND event IS NULL AND matcher IS NULL AND script IS NULL)
    OR
    (type = 'HOOK'
        AND event IS NOT NULL
        AND script IS NOT NULL
        AND guard_type IS NULL
        AND decision IS NULL
        AND jsonb_array_length(patterns) = 0)
);
