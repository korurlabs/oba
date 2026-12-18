-- Oba Database Schema - Kazan: Drop Compliance Risk Requirements
-- V1_2_215__Kazan_Drop_Compliance_Risk_Requirements.sql
--
-- Since V1_2_193 the requirements of a risk are derived from its controls
-- (kazan.compliance_risk_controls joined to kazan.compliance_control_requirements), and no
-- entity or query reads or writes kazan.compliance_risk_requirements any more. The table is
-- dead weight, so it is dropped. This is IRREVERSIBLE and destroys the rows still in it; the
-- same links live on as risk to control links created by V1_2_193.
--
-- Dropping the table also drops its primary key compliance_risk_requirements_pk, its
-- foreign keys to kazan.compliance_risks and kazan.compliance_requirements and its index
-- compliance_risk_requirements_requirement_id_idx. No other object depends on it.

DROP TABLE kazan.compliance_risk_requirements;
