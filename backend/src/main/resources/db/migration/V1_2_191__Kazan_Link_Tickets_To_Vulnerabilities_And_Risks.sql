-- Oba Database Schema - Kazan: Link Tickets To Vulnerabilities And Risks
-- V1_2_191__Kazan_Link_Tickets_To_Vulnerabilities_And_Risks.sql
--
-- A ticket can name the vulnerability it fixes (ISO 27001 A.8.8) and the risk whose treatment it carries
-- out (clause 6.1.3), so the remediation work is traceable from the compliance chain to the board.
-- Both links are optional; existing tickets stay unlinked.
--
-- Changes:
--   tickets.vulnerability_id  new, the vulnerability the ticket fixes (null when none).
--   tickets.risk_id           new, the risk whose treatment the ticket carries out (null when none).
--
-- Delete rules:
--   tickets_vulnerability_id_fk ON DELETE SET NULL: hard deleting a vulnerability keeps its tickets,
--     which become unlinked. A soft deleted vulnerability keeps its id on the ticket.
--   tickets_risk_id_fk ON DELETE SET NULL: hard deleting a risk keeps its tickets, which become
--     unlinked. A soft deleted risk keeps its id on the ticket.
--
-- Indexes:
--   tickets_vulnerability_id_idx  foreign key, the tickets of one vulnerability, and the clearing of
--                                 ids when a vulnerability is hard deleted; partial, as most tickets
--                                 have no vulnerability.
--   tickets_risk_id_idx           foreign key, the tickets of one risk, and the clearing of ids when
--                                 a risk is hard deleted; partial, as most tickets have no risk.

-- =====================================================
-- 1. Ticket vulnerability
-- =====================================================

ALTER TABLE kazan.tickets
    ADD COLUMN vulnerability_id UUID NULL,
    ADD CONSTRAINT tickets_vulnerability_id_fk FOREIGN KEY (vulnerability_id) REFERENCES kazan.vulnerabilities (id) ON DELETE SET NULL;

CREATE INDEX tickets_vulnerability_id_idx ON kazan.tickets USING btree (vulnerability_id) WHERE vulnerability_id IS NOT NULL;

-- =====================================================
-- 2. Ticket risk
-- =====================================================

ALTER TABLE kazan.tickets
    ADD COLUMN risk_id UUID NULL,
    ADD CONSTRAINT tickets_risk_id_fk FOREIGN KEY (risk_id) REFERENCES kazan.compliance_risks (id) ON DELETE SET NULL;

CREATE INDEX tickets_risk_id_idx ON kazan.tickets USING btree (risk_id) WHERE risk_id IS NOT NULL;
