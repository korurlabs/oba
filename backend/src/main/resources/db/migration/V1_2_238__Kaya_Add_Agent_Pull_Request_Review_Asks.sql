-- Oba Database Schema - Kaya: Add Agent Pull Request Review Asks
-- V1_2_238__Kaya_Add_Agent_Pull_Request_Review_Asks.sql
--
-- The reviewer agent is asked to review an agent's pull request by a fire of its routine. A GitHub delivery
-- that is lost or blocked, or a routine session that fails, would leave the pull request waiting for that
-- review forever, so the sweep asks again for a head that still has no verdict. The pull request keeps which
-- head was last asked for, when and how often, so one head is asked for at most once per wait and only a few
-- times in all, and which head the reviewer agent last gave its verdict on, so a reviewed head is never asked
-- for again.
--
-- Changes:
--   agent_pull_requests.review_fired_head_sha  new, the head the reviewer agent was last asked to review
--                                              (null before the first ask, such as for every pull request
--                                              of before this change).
--   agent_pull_requests.review_fired_at        new, the moment of that ask (null with it).
--   agent_pull_requests.review_fire_count      new, how often that head was asked for (0 before the first ask).
--   agent_pull_requests.reviewed_head_sha      new, the head the reviewer agent last posted its verdict on
--                                              through Kaya (null while it posted none).

-- =====================================================
-- 1. Agent pull request review asks
-- =====================================================

ALTER TABLE kaya.agent_pull_requests
    ADD COLUMN review_fired_head_sha CHAR(40),
    ADD COLUMN review_fired_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN review_fire_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN reviewed_head_sha CHAR(40);
