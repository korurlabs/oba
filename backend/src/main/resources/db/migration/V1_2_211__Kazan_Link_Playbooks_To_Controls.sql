-- Oba Database Schema - Kazan: Link Playbooks To Controls
-- V1_2_211__Kazan_Link_Playbooks_To_Controls.sql
--
-- A playbook answers an incident scenario (ISO/IEC 27001:2022 A.5.24 to A.5.26), so it links to
-- the controls it implements.
--
-- A playbook has no asset link of its own: its assets are the assets of its runbooks
-- (kazan.playbook_runbooks joined to kazan.runbook_assets), read when it is shown, so the two can
-- never disagree.
--
-- The playbook owns kazan.playbook_controls. It holds only the pair, like
-- kazan.runbook_controls. The application checks that a linked control belongs to the
-- organization of the playbook.
--
-- Delete rules:
--   playbook_controls_playbook_id_fk ON DELETE CASCADE: deleting the playbook row deletes its
--     links. Playbooks are soft deleted, so only an organization delete removes one; the links
--     of a soft deleted playbook stay and are not read.
--   playbook_controls_control_id_fk ON DELETE CASCADE: controls are hard deleted, and deleting
--     one removes its links.
--
-- Indexes:
--   The primary key leads with the playbook and serves its foreign key and the links of one
--     playbook.
--   playbook_controls_control_id_idx serves the foreign key to the control and the playbooks of a
--     control.

-- =====================================================
-- 1. Create tables
-- =====================================================

-- Join table of a playbook and the controls it implements; the playbook owns it.
CREATE TABLE kazan.playbook_controls (
    playbook_id UUID NOT NULL,
    control_id UUID NOT NULL,
    CONSTRAINT playbook_controls_pk PRIMARY KEY (playbook_id, control_id),
    CONSTRAINT playbook_controls_playbook_id_fk FOREIGN KEY (playbook_id) REFERENCES kazan.playbooks (id) ON DELETE CASCADE,
    CONSTRAINT playbook_controls_control_id_fk FOREIGN KEY (control_id) REFERENCES kazan.compliance_controls (id) ON DELETE CASCADE
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX playbook_controls_control_id_idx ON kazan.playbook_controls USING btree (control_id);
