-- Oba Database Schema - Kaya: Add Agent Pull Request Folder Refusal
-- V1_2_317__Kaya_Add_Agent_Pull_Request_Folder_Refusal.sql
--
-- A head that does not fit the folder the repository's review entry names is reported with a ticket comment
-- and a check run. The pull request keeps that head, so it is not reported a second time.
--
-- Changes:
--   agent_pull_requests.folder_refused_head_sha  new, the last head reported as not fitting that folder
--                                                (null while none was reported).

ALTER TABLE kaya.agent_pull_requests
    ADD COLUMN folder_refused_head_sha CHAR(40);
