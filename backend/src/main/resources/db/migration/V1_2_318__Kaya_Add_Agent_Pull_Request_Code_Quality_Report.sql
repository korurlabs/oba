-- Oba Database Schema - Kaya: Add Agent Pull Request Code Quality Report
-- V1_2_318__Kaya_Add_Agent_Pull_Request_Code_Quality_Report.sql
--
-- A head with an open code quality warning is reported with a ticket comment and a check run, so the agent
-- that builds sees the warning. The pull request keeps that head, so it is not reported a second time.
--
-- Changes:
--   agent_pull_requests.code_quality_head_sha  new, the last head reported for an open warning
--                                              (null while none was reported).

ALTER TABLE kaya.agent_pull_requests
    ADD COLUMN code_quality_head_sha CHAR(40) NULL;
