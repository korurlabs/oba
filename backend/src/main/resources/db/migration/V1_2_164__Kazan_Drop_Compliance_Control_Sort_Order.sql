-- Oba Database Schema - Kazan: Drop Compliance Control Sort Order
-- V1_2_164__Kazan_Drop_Compliance_Control_Sort_Order.sql
--
-- sort_order was a manual position within a category from before controls had keys.
-- Nobody sets it any more (every row holds 0) and the web app does not use it: controls
-- are now listed by category, then by their number within the organization, or sorted
-- client side. V1_2_160 read it only once, to number the existing controls.

-- =====================================================
-- kazan.compliance_controls
-- =====================================================

ALTER TABLE kazan.compliance_controls DROP CONSTRAINT compliance_controls_sort_order_ck;

ALTER TABLE kazan.compliance_controls DROP COLUMN sort_order;
