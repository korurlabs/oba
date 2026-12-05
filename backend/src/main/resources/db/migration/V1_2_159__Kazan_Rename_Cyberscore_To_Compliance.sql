-- Oba Database Schema - Kazan: Rename Cyberscore To Compliance
-- V1_2_159__Kazan_Rename_Cyberscore_To_Compliance.sql
--
-- The cyberscore becomes the compliance score, and its checks become controls: the
-- first step of the Compliance area of Kazan, which later adds frameworks, requirements,
-- assets and evidence. This migration only renames; no row, column, value meaning or
-- rule changes.
--
--   kazan.cyberscore_checks     -> kazan.compliance_controls
--   kazan.cyberscores           -> kazan.compliance_scores
--   kazan.cyberscore_snapshots  -> kazan.compliance_score_snapshots
--
-- Every constraint, index and enum type is renamed to match its table. The snapshot event
-- types CHECK_CREATED, CHECK_UPDATED, CHECK_OUTCOME_CHANGED and CHECK_DELETED become
-- CONTROL_*; existing snapshot rows follow the renamed values automatically, because
-- ALTER TYPE ... RENAME VALUE changes the label, not the stored value.
--
-- The delete rules and indexes described in V1_2_135 are unchanged.

-- =====================================================
-- 1. Rename enum types and values
-- =====================================================

ALTER TYPE kazan_cyberscore_check_category_enum RENAME TO kazan_compliance_control_category_enum;
ALTER TYPE kazan_cyberscore_check_outcome_enum RENAME TO kazan_compliance_control_outcome_enum;
ALTER TYPE kazan_cyberscore_check_status_enum RENAME TO kazan_compliance_control_status_enum;
ALTER TYPE kazan_cyberscore_level_enum RENAME TO kazan_compliance_score_level_enum;
ALTER TYPE kazan_cyberscore_snapshot_event_type_enum RENAME TO kazan_compliance_score_snapshot_event_type_enum;

ALTER TYPE kazan_compliance_score_snapshot_event_type_enum RENAME VALUE 'CHECK_CREATED' TO 'CONTROL_CREATED';
ALTER TYPE kazan_compliance_score_snapshot_event_type_enum RENAME VALUE 'CHECK_UPDATED' TO 'CONTROL_UPDATED';
ALTER TYPE kazan_compliance_score_snapshot_event_type_enum RENAME VALUE 'CHECK_OUTCOME_CHANGED' TO 'CONTROL_OUTCOME_CHANGED';
ALTER TYPE kazan_compliance_score_snapshot_event_type_enum RENAME VALUE 'CHECK_DELETED' TO 'CONTROL_DELETED';

-- =====================================================
-- 2. Rename tables
-- =====================================================

ALTER TABLE kazan.cyberscore_checks RENAME TO compliance_controls;
ALTER TABLE kazan.cyberscores RENAME TO compliance_scores;
ALTER TABLE kazan.cyberscore_snapshots RENAME TO compliance_score_snapshots;

-- =====================================================
-- 3. Rename constraints
-- =====================================================

ALTER TABLE kazan.compliance_controls RENAME CONSTRAINT cyberscore_checks_pk TO compliance_controls_pk;
ALTER TABLE kazan.compliance_controls RENAME CONSTRAINT cyberscore_checks_organization_id_fk TO compliance_controls_organization_id_fk;
ALTER TABLE kazan.compliance_controls RENAME CONSTRAINT cyberscore_checks_organization_id_name_uk TO compliance_controls_organization_id_name_uk;
ALTER TABLE kazan.compliance_controls RENAME CONSTRAINT cyberscore_checks_weight_ck TO compliance_controls_weight_ck;
ALTER TABLE kazan.compliance_controls RENAME CONSTRAINT cyberscore_checks_sort_order_ck TO compliance_controls_sort_order_ck;

ALTER TABLE kazan.compliance_scores RENAME CONSTRAINT cyberscores_pk TO compliance_scores_pk;
ALTER TABLE kazan.compliance_scores RENAME CONSTRAINT cyberscores_organization_id_fk TO compliance_scores_organization_id_fk;
ALTER TABLE kazan.compliance_scores RENAME CONSTRAINT cyberscores_organization_id_uk TO compliance_scores_organization_id_uk;
ALTER TABLE kazan.compliance_scores RENAME CONSTRAINT cyberscores_score_percentage_ck TO compliance_scores_score_percentage_ck;

ALTER TABLE kazan.compliance_score_snapshots RENAME CONSTRAINT cyberscore_snapshots_pk TO compliance_score_snapshots_pk;
ALTER TABLE kazan.compliance_score_snapshots RENAME CONSTRAINT cyberscore_snapshots_organization_id_fk TO compliance_score_snapshots_organization_id_fk;
ALTER TABLE kazan.compliance_score_snapshots RENAME CONSTRAINT cyberscore_snapshots_performed_by_id_fk TO compliance_score_snapshots_performed_by_id_fk;
ALTER TABLE kazan.compliance_score_snapshots RENAME CONSTRAINT cyberscore_snapshots_score_percentage_ck TO compliance_score_snapshots_score_percentage_ck;

-- =====================================================
-- 4. Rename indexes
-- =====================================================

ALTER INDEX kazan.cyberscore_snapshots_organization_id_taken_at_idx RENAME TO compliance_score_snapshots_organization_id_taken_at_idx;
ALTER INDEX kazan.cyberscore_snapshots_performed_by_id_idx RENAME TO compliance_score_snapshots_performed_by_id_idx;
