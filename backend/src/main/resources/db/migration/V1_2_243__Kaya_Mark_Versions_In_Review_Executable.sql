-- Oba Database Schema - Kaya: Mark Versions In Review Executable
-- V1_2_242__Kaya_Mark_Versions_In_Review_Executable.sql
--
-- Sets executable_change on every version that waits for a review. These
-- versions were flagged by a narrower check before this release, so a flag of
-- false on them says nothing about what they run. A version marked executable
-- waits for an OWNER and is never decided by the reviewer agent. Resubmitting a
-- version computes its flag again with the current check.

UPDATE kaya.versions
SET executable_change = true,
    updated_at = CURRENT_TIMESTAMP
WHERE status = 'IN_REVIEW'
  AND NOT executable_change;
