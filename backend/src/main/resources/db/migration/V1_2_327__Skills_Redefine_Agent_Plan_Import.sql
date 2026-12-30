-- Oba Database Schema - Skills: Redefine The Agent Plan Import
-- V1_2_327__Skills_Redefine_Agent_Plan_Import.sql
--
-- The trigger on kazan.ticket_agent_plans imports every row written there into the plans of the agent
-- configuration app. PL/pgSQL resolves the names in a function body when the function runs, not when
-- it is created, so after the schema rename the bodies still named the former schema and the trigger
-- would fail any write to that table. Both functions are redefined with the same logic against schema
-- skills; the trigger calls the trigger function by object id and needs no change.

-- =====================================================
-- 1. Redefine the import of one plan row
-- =====================================================

-- Imports one row of kazan.ticket_agent_plans into the plan of its ticket, and can run again for the same
-- row: a version that was imported is left as it is, a decision is imported once, and the plan takes its
-- state from this row only when no newer version exists.
CREATE OR REPLACE FUNCTION skills.import_agent_plan(old_plan_id UUID) RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE
    old_plan kazan.ticket_agent_plans%ROWTYPE;
    imported_plan_id UUID;
    imported_version_id UUID;
    imported_repository_id UUID;
    plan_remote_url TEXT;
    ticket_title TEXT;
    plan_latest_number INTEGER;
BEGIN
    SELECT * INTO old_plan FROM kazan.ticket_agent_plans WHERE id = old_plan_id;
    IF NOT FOUND THEN
        RETURN;
    END IF;

    SELECT left(title, 300) INTO ticket_title FROM kazan.tickets WHERE id = old_plan.ticket_id;

    plan_remote_url := lower('github.com/' || old_plan.repository_full_name);
    INSERT INTO skills.repositories (organization_id, name, remote_url)
    VALUES (old_plan.organization_id, left(regexp_replace(old_plan.repository_full_name, '^.*/', ''), 100), plan_remote_url)
    ON CONFLICT ON CONSTRAINT repositories_organization_id_remote_url_uk DO NOTHING;
    SELECT id INTO imported_repository_id FROM skills.repositories
    WHERE organization_id = old_plan.organization_id AND repositories.remote_url = plan_remote_url;

    SELECT id, latest_version_number INTO imported_plan_id, plan_latest_number
    FROM skills.plans WHERE ticket_id = old_plan.ticket_id;
    IF imported_plan_id IS NULL THEN
        INSERT INTO skills.plans (organization_id, repository_id, kind, ticket_id, title, user_id, last_changed_at)
        VALUES (old_plan.organization_id, imported_repository_id, 'AGENT', old_plan.ticket_id, ticket_title,
                old_plan.agent_user_id, old_plan.created_at)
        RETURNING id, latest_version_number INTO imported_plan_id, plan_latest_number;
    END IF;

    SELECT plan_version_id INTO imported_version_id FROM skills.agent_plan_versions WHERE id = old_plan.id;
    IF imported_version_id IS NULL THEN
        INSERT INTO skills.plan_versions (plan_id, number, source, content, content_sha256, line_count, captured_at)
        VALUES (imported_plan_id, old_plan.version_number, 'AGENT_RUN', left(old_plan.content, 200000),
                old_plan.content_sha256,
                GREATEST(1, array_length(regexp_split_to_array(old_plan.content, E'\r?\n'), 1)),
                old_plan.created_at)
        RETURNING id INTO imported_version_id;

        INSERT INTO skills.agent_plan_versions
            (id, version_number, repository_full_name, ticket_sha256, file_scope, organization_id, ticket_id,
             agent_user_id, run_id, plan_id, plan_version_id, created_at, updated_at)
        VALUES (old_plan.id, old_plan.version_number, old_plan.repository_full_name, old_plan.ticket_sha256,
                old_plan.file_scope, old_plan.organization_id, old_plan.ticket_id, old_plan.agent_user_id,
                old_plan.run_id, imported_plan_id, imported_version_id, old_plan.created_at, now());
    END IF;

    IF old_plan.state IN ('APPROVED', 'REJECTED') AND old_plan.decided_by_user_id IS NOT NULL
       AND NOT EXISTS (SELECT 1 FROM skills.plan_feedback
                       WHERE version_id = imported_version_id AND decision IN ('APPROVE', 'REQUEST_CHANGES')) THEN
        INSERT INTO skills.plan_feedback (plan_id, version_id, reviewer_id, decision, comment, created_at, updated_at)
        VALUES (imported_plan_id, imported_version_id, old_plan.decided_by_user_id,
                CASE old_plan.state WHEN 'APPROVED' THEN 'APPROVE' ELSE 'REQUEST_CHANGES' END::plan_plan_feedback_decision_enum,
                CASE old_plan.state
                    WHEN 'APPROVED' THEN NULLIF(left(old_plan.decision_comment, 4000), '')
                    ELSE COALESCE(NULLIF(left(old_plan.decision_comment, 4000), ''), 'Changes requested.')
                END,
                COALESCE(old_plan.decided_at, now()), now());
        UPDATE skills.plans SET open_feedback_count = open_feedback_count + 1 WHERE id = imported_plan_id;
    END IF;

    IF old_plan.version_number >= plan_latest_number THEN
        UPDATE skills.plans
        SET latest_version_number = old_plan.version_number,
            review_state = CASE old_plan.state
                WHEN 'APPROVED' THEN 'APPROVED'
                WHEN 'REJECTED' THEN 'CHANGES_REQUESTED'
                ELSE 'OPEN'
            END::plan_plan_review_state_enum,
            repository_id = imported_repository_id,
            user_id = old_plan.agent_user_id,
            last_changed_at = GREATEST(last_changed_at, COALESCE(old_plan.decided_at, old_plan.created_at)),
            updated_at = now()
        WHERE id = imported_plan_id;
    END IF;
END
$$;

-- =====================================================
-- 2. Redefine the trigger function
-- =====================================================

CREATE OR REPLACE FUNCTION skills.import_agent_plan_of_row() RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM skills.import_agent_plan(NEW.id);
    RETURN NEW;
END
$$;
