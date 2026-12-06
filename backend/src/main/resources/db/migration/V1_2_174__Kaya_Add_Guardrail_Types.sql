-- Oba Database Schema - Kaya: Add Guardrail Types
-- V1_2_174__Kaya_Add_Guardrail_Types.sql
--
-- A guardrail is now one of two stored, tool-neutral types: PERMISSION (a decision on
-- patterns) or HOOK (an event, a matcher and a script). Every stored guardrail so far
-- denies the patterns in its deny list, so existing rows become DENY permissions.
-- A guardrail without deny patterns enforced nothing; it is a plain rule and has to move
-- to .agents/rules/ before this migration can run.

-- =====================================================
-- Enum types
-- =====================================================

CREATE TYPE guardrail_guardrail_type_enum AS ENUM ('PERMISSION', 'HOOK');
CREATE TYPE guardrail_guardrail_decision_enum AS ENUM ('ALLOW', 'ASK', 'DENY');
CREATE TYPE guardrail_guardrail_hook_event_enum AS ENUM (
    'PRE_TOOL_USE', 'POST_TOOL_USE', 'PERMISSION_REQUEST', 'USER_PROMPT_SUBMIT',
    'SESSION_START', 'SESSION_END', 'STOP', 'SUBAGENT_START', 'SUBAGENT_STOP',
    'PRE_COMPACT', 'POST_COMPACT'
);

-- =====================================================
-- Guard: no guardrail without deny patterns
-- =====================================================

-- Fails the whole migration, so no row is converted into a PERMISSION without patterns.
DO $$
DECLARE
    empty_count INTEGER;
BEGIN
    SELECT count(*) INTO empty_count FROM kaya.guardrails WHERE jsonb_array_length(deny) = 0;
    IF empty_count > 0 THEN
        RAISE EXCEPTION 'kaya.guardrails holds % row(s) with an empty deny list; move each to .agents/rules/ and re-sync its pack version before this migration', empty_count;
    END IF;
END
$$;

-- =====================================================
-- kaya.guardrails: new columns
-- =====================================================

ALTER TABLE kaya.guardrails
    ADD COLUMN type guardrail_guardrail_type_enum,
    ADD COLUMN decision guardrail_guardrail_decision_enum,
    ADD COLUMN event guardrail_guardrail_hook_event_enum,
    ADD COLUMN matcher VARCHAR(200),
    ADD COLUMN script VARCHAR(500);

UPDATE kaya.guardrails SET type = 'PERMISSION', decision = 'DENY';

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
        AND decision IS NOT NULL
        AND jsonb_array_length(patterns) BETWEEN 1 AND 20
        AND event IS NULL AND matcher IS NULL AND script IS NULL)
    OR
    (type = 'HOOK'
        AND event IS NOT NULL
        AND script IS NOT NULL
        AND decision IS NULL
        AND jsonb_array_length(patterns) = 0)
);
