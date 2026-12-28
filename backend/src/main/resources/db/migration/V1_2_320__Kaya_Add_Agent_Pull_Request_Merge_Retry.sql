-- Oba Database Schema - Kaya: Add Agent Pull Request Merge Retry
-- V1_2_320__Kaya_Add_Agent_Pull_Request_Merge_Retry.sql
--
-- An approved pull request with green checks and auto-merge on can stay out of the merge queue until auto-merge
-- is turned off and on again. The sweep does that a limited number of times per head, so it keeps what it saw
-- and did for one head. No index: the row is only read by its id.
--
-- Changes:
--   agent_pull_requests.merge_stuck_head_sha  new, the head the other four columns belong to.
--   agent_pull_requests.merge_stuck_since     new, first stuck sighting or last attempt (null while not stuck).
--   agent_pull_requests.merge_retry_count, merge_retry_open, merge_left_to_person  new, the attempts made,
--                                             an attempt without a stored end, and the head left to a person.

ALTER TABLE kaya.agent_pull_requests
    ADD COLUMN merge_stuck_head_sha CHAR(40)                 NULL,
    ADD COLUMN merge_stuck_since    TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN merge_retry_count    INTEGER                  NOT NULL DEFAULT 0,
    ADD COLUMN merge_retry_open     BOOLEAN                  NOT NULL DEFAULT FALSE,
    ADD COLUMN merge_left_to_person BOOLEAN                  NOT NULL DEFAULT FALSE;
