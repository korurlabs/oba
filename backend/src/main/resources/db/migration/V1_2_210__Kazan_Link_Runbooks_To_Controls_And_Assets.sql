-- Oba Database Schema - Kazan: Link Runbooks To Controls And Assets
-- V1_2_210__Kazan_Link_Runbooks_To_Controls_And_Assets.sql
--
-- A runbook is how a control is carried out: "Restore Postgres" implements the backup control
-- (ISO/IEC 27001:2022 A.8.13), and the documented operating procedures and ICT readiness for
-- business continuity (A.5.37, A.5.30) name the systems a procedure acts on. So a runbook links
-- to the controls it implements and to the inventory assets it acts on.
--
-- The runbook owns kazan.runbook_controls and kazan.runbook_assets. They hold only the pair, like
-- kazan.compliance_control_assets and kazan.vulnerability_assets. The application checks that a
-- linked control or asset belongs to the organization of the runbook.
--
-- Delete rules:
--   runbook_controls_runbook_id_fk and runbook_assets_runbook_id_fk ON DELETE CASCADE: deleting
--     the runbook row deletes its links. Runbooks are soft deleted, so only an organization
--     delete removes one; the links of a soft deleted runbook stay and are not read.
--   runbook_controls_control_id_fk ON DELETE CASCADE: controls are hard deleted, and deleting
--     one removes its links.
--   runbook_assets_asset_id_fk ON DELETE CASCADE: deleting an asset removes its links.
--
-- Indexes:
--   Each primary key leads with the runbook and serves its foreign key and the links of one
--     runbook.
--   runbook_controls_control_id_idx and runbook_assets_asset_id_idx serve the foreign key to the
--     other side and the runbooks of a control or an asset.

-- =====================================================
-- 1. Create tables
-- =====================================================

-- Join table of a runbook and the controls it implements; the runbook owns it.
CREATE TABLE kazan.runbook_controls (
    runbook_id UUID NOT NULL,
    control_id UUID NOT NULL,
    CONSTRAINT runbook_controls_pk PRIMARY KEY (runbook_id, control_id),
    CONSTRAINT runbook_controls_runbook_id_fk FOREIGN KEY (runbook_id) REFERENCES kazan.runbooks (id) ON DELETE CASCADE,
    CONSTRAINT runbook_controls_control_id_fk FOREIGN KEY (control_id) REFERENCES kazan.compliance_controls (id) ON DELETE CASCADE
);

-- Join table of a runbook and the inventory assets it acts on; the runbook owns it.
CREATE TABLE kazan.runbook_assets (
    runbook_id UUID NOT NULL,
    asset_id UUID NOT NULL,
    CONSTRAINT runbook_assets_pk PRIMARY KEY (runbook_id, asset_id),
    CONSTRAINT runbook_assets_runbook_id_fk FOREIGN KEY (runbook_id) REFERENCES kazan.runbooks (id) ON DELETE CASCADE,
    CONSTRAINT runbook_assets_asset_id_fk FOREIGN KEY (asset_id) REFERENCES kazan.compliance_assets (id) ON DELETE CASCADE
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX runbook_controls_control_id_idx ON kazan.runbook_controls USING btree (control_id);
CREATE INDEX runbook_assets_asset_id_idx ON kazan.runbook_assets USING btree (asset_id);
