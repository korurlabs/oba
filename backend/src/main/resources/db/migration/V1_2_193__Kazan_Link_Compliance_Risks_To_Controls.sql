-- Oba Database Schema - Kazan: Link Compliance Risks To Controls
-- V1_2_193__Kazan_Link_Compliance_Risks_To_Controls.sql
--
-- A risk is treated by the organization's own controls, so a risk now links to the
-- controls chosen for it instead of to framework requirements. The requirements a risk
-- touches follow from those controls. kazan.compliance_risk_controls holds only the
-- pair; the risk owns it. The application checks that a linked control belongs to the
-- risk's organization.
--
-- Existing data: every link of a risk to a requirement (soft deleted risks included,
-- their links stay as they were) becomes a link to every control of the same
-- organization that meets that requirement. A requirement that no control of the
-- organization meets adds nothing; the migration reports how many requirement links
-- found no control. kazan.compliance_risk_requirements is not changed here.
--
-- Delete rules:
--   compliance_risk_controls_risk_id_fk ON DELETE CASCADE: deleting a risk row deletes
--     its links. Risks are soft deleted, so only an organization delete removes one; the
--     links of a soft deleted risk stay and are not read.
--   compliance_risk_controls_control_id_fk ON DELETE CASCADE: controls are hard deleted,
--     and deleting one removes its links to risks.
--
-- Indexes:
--   The primary key leads with risk_id and serves the risk foreign key and the controls
--     of a risk.
--   compliance_risk_controls_control_id_idx serves the control foreign key, the risks of
--     a control and the list filter by control.

-- =====================================================
-- 1. Create tables
-- =====================================================

-- Join table of a risk and the controls that treat it; the risk owns it.
CREATE TABLE kazan.compliance_risk_controls (
    risk_id UUID NOT NULL,
    control_id UUID NOT NULL,
    CONSTRAINT compliance_risk_controls_pk PRIMARY KEY (risk_id, control_id),
    CONSTRAINT compliance_risk_controls_risk_id_fk FOREIGN KEY (risk_id) REFERENCES kazan.compliance_risks (id) ON DELETE CASCADE,
    CONSTRAINT compliance_risk_controls_control_id_fk FOREIGN KEY (control_id) REFERENCES kazan.compliance_controls (id) ON DELETE CASCADE
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX compliance_risk_controls_control_id_idx ON kazan.compliance_risk_controls USING btree (control_id);

-- =====================================================
-- 3. Convert the requirement links to control links
-- =====================================================

INSERT INTO kazan.compliance_risk_controls (risk_id, control_id)
SELECT DISTINCT rr.risk_id, cr.control_id
FROM kazan.compliance_risk_requirements rr
JOIN kazan.compliance_risks r ON r.id = rr.risk_id
JOIN kazan.compliance_control_requirements cr ON cr.requirement_id = rr.requirement_id
JOIN kazan.compliance_controls c ON c.id = cr.control_id AND c.organization_id = r.organization_id;

DO $$
DECLARE
    unmatched_links BIGINT;
BEGIN
    SELECT count(*) INTO unmatched_links
    FROM kazan.compliance_risk_requirements rr
    JOIN kazan.compliance_risks r ON r.id = rr.risk_id
    WHERE NOT EXISTS (
        SELECT 1
        FROM kazan.compliance_control_requirements cr
        JOIN kazan.compliance_controls c ON c.id = cr.control_id AND c.organization_id = r.organization_id
        WHERE cr.requirement_id = rr.requirement_id
    );

    RAISE NOTICE 'Risk requirement links without a control: %', unmatched_links;
END $$;
