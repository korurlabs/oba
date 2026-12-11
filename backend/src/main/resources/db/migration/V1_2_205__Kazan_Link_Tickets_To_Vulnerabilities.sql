-- Oba Database Schema - Kazan: Link Tickets To Vulnerabilities
-- V1_2_205__Kazan_Link_Tickets_To_Vulnerabilities.sql
--
-- A ticket can name the vulnerability it fixes (ISO 27001 A.8.8), so the remediation of a vulnerability is
-- traceable from the vulnerability register to the board. A ticket fixes at most one vulnerability, while a
-- vulnerability may be fixed by several tickets. The link is optional; existing tickets stay unlinked.
--
-- Changes:
--   tickets.vulnerability_id  new, the vulnerability the ticket fixes (null when none).
--
-- Delete rules:
--   tickets_vulnerability_id_fk ON DELETE SET NULL: hard deleting a vulnerability keeps its tickets, which
--     become unlinked. A soft deleted vulnerability keeps its id on the ticket.
--
-- Indexes:
--   tickets_vulnerability_id_idx  foreign key, the tickets of one vulnerability, and the clearing of ids when
--                                 a vulnerability is hard deleted; partial, as most tickets have no
--                                 vulnerability.

-- =====================================================
-- 1. Ticket vulnerability
-- =====================================================

ALTER TABLE kazan.tickets
    ADD COLUMN vulnerability_id UUID NULL,
    ADD CONSTRAINT tickets_vulnerability_id_fk FOREIGN KEY (vulnerability_id) REFERENCES kazan.vulnerabilities (id) ON DELETE SET NULL;

CREATE INDEX tickets_vulnerability_id_idx ON kazan.tickets USING btree (vulnerability_id) WHERE vulnerability_id IS NOT NULL;
