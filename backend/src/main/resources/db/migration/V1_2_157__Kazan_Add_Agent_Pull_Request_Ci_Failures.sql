-- Oba Database Schema - Kazan Add Agent Pull Request Ci Failures
-- V1_2_157__Kazan_Add_Agent_Pull_Request_Ci_Failures.sql
--
-- kazan.ticket_agent_pull_requests.ci_failures holds the GitHub Actions
-- workflow runs that failed on the head of an agent run's pull request when
-- its CI verdict turned RED: per run the workflow name and the link to the
-- run on github.com, as a JSON array. The brief of a CI_FIX run serves them,
-- so the session starts from the checks that failed instead of guessing.
--
-- The list is stored on the pull request, not on the CI_FIX run, because the
-- verdict is read once per head while a CI_FIX run is also queued later,
-- when a run on the ticket ends, a person releases a held run or retries a
-- failed one; each of those reads the same list. A push of a new head clears
-- the column with the verdict, so a brief never names failures of an older
-- head.
--
-- The column is NULL on every existing row and on any head whose verdict is
-- not RED; a CI_FIX brief then serves an empty list.

-- =====================================================
-- 1. Add columns
-- =====================================================

ALTER TABLE kazan.ticket_agent_pull_requests
    ADD COLUMN ci_failures JSONB;
