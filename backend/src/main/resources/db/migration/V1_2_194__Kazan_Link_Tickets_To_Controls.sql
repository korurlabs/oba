-- Oba Database Schema - Kazan: Link Tickets To Controls
-- V1_2_194__Kazan_Link_Tickets_To_Controls.sql
--
-- A ticket can name the compliance control whose work it carries out, so the work is traceable from the
-- control to the board. The link is optional; existing tickets stay unlinked.
--
-- Changes:
--   tickets.control_id  new, the control the ticket belongs to (null when none).
--
-- Delete rules:
--   tickets_control_id_fk ON DELETE SET NULL: hard deleting a control keeps its tickets, which become
--     unlinked.
--
-- Indexes:
--   tickets_control_id_idx  foreign key, the tickets of one control, and the clearing of ids when a
--                           control is hard deleted; partial, as most tickets have no control.

-- =====================================================
-- 1. Ticket control
-- =====================================================

ALTER TABLE kazan.tickets
    ADD COLUMN control_id UUID NULL,
    ADD CONSTRAINT tickets_control_id_fk FOREIGN KEY (control_id) REFERENCES kazan.compliance_controls (id) ON DELETE SET NULL;

CREATE INDEX tickets_control_id_idx ON kazan.tickets USING btree (control_id) WHERE control_id IS NOT NULL;
