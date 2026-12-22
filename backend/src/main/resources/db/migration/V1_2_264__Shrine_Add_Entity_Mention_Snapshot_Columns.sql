-- Oba Database Schema - Shrine: Add Entity Mention Snapshot Columns
-- V1_2_264__Shrine_Add_Entity_Mention_Snapshot_Columns.sql
--
-- A mention row keeps what the mention looked like at the last save of its
-- source: whether the user was reached only by a broadcast, the label of the
-- target and the order of the target in the text.
--
-- via_broadcast and position have defaults, so existing rows are valid and the
-- previous release, which does not write these columns, keeps working during a
-- rollout. target_label is null on rows written without a label.
--
-- No index and no foreign key: the columns are read and written with the row.
-- The rows of one source are found through entity_mentions_uk, and they are too
-- few to need an index for their order.

-- =====================================================
-- 1. Alter tables
-- =====================================================

ALTER TABLE shrine.entity_mentions
    ADD COLUMN via_broadcast BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN target_label VARCHAR(600) NULL,
    ADD COLUMN position INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT entity_mentions_position_ck CHECK (position >= 0);
