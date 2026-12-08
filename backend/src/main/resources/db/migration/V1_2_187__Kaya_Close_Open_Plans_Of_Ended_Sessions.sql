-- Oba Database Schema - Kaya: Close Open Plans Of Ended Sessions
-- V1_2_185__Kaya_Close_Open_Plans_Of_Ended_Sessions.sql
--
-- Sets CLOSED on every SPEC and SESSION plan that is still OPEN although the
-- session that wrote its latest version has ended, or was deleted (the plan's
-- latest_session_id is then null). From now on the ingest closes such a plan when
-- its session reports its end; this file does the same once for the plans that
-- were left open before.
--
-- AGENT plans are left as they are: their run ended long before an ADMIN or
-- OWNER decides them, and their decision queues the next run.

UPDATE kaya.plans p
SET review_state = 'CLOSED',
    updated_at = CURRENT_TIMESTAMP
WHERE p.review_state = 'OPEN'
  AND p.kind <> 'AGENT'
  AND (p.latest_session_id IS NULL
       OR EXISTS (SELECT 1
                  FROM kaya.sessions s
                  WHERE s.id = p.latest_session_id
                    AND s.ended));
