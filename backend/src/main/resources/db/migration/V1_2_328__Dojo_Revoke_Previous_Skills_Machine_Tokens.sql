-- Oba Database Schema - Dojo: Revoke The Previous Skills Machine Tokens
-- V1_2_328__Dojo_Revoke_Previous_Skills_Machine_Tokens.sql
--
-- Skills machine tokens now start with skt_, and the API routes a bearer token to its kind by that
-- prefix and stores only the SHA-256 of the whole token. Every machine token issued before this
-- release carries the former prefix, so no request can present it any more: the API does not accept
-- the former prefix, and its hash could never match a token with the new one. Each machine registers
-- again and receives a new token; that includes the cloud key of each agent, which is a machine token
-- whose user is the agent.
--
-- The rows of those tokens are revoked rather than deleted, so a machine keeps the record of when its
-- token was issued and last used. Without this, they would still count as live: a machine would list
-- a token that cannot sign in, the expiry alerts would warn about tokens nobody can use, and the
-- unique index on (kind, subject_id) for live tokens would keep a slot taken. Every SKILLS_MACHINE
-- row that exists when this runs was issued with the former prefix, so the kind alone selects them.

UPDATE dojo.api_tokens
SET revoked_at = now(),
    updated_at = now()
WHERE kind = 'SKILLS_MACHINE'
  AND revoked_at IS NULL;
