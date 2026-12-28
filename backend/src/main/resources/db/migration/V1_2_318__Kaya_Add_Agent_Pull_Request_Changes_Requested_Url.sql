-- Oba Database Schema - Kaya: Add Agent Pull Request Changes Requested Url
-- V1_2_318__Kaya_Add_Agent_Pull_Request_Changes_Requested_Url.sql
--
-- The reviewer agent's request for changes is kept by its GitHub link, so an approval clears only the request
-- it read before it was posted, never one that arrived while it was on its way.
--
-- Changes:
--   agent_pull_requests.changes_requested_url  new, the GitHub link of the last verdict when it was a request
--                                              for changes (null after an approval or before a verdict).

ALTER TABLE kaya.agent_pull_requests
    ADD COLUMN changes_requested_url TEXT NULL;
