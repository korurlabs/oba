-- Oba Database Schema - Kazan: Add Device Posture Evidence Type
-- V1_2_260__Kazan_Add_Device_Posture_Evidence_Type.sql
--
-- Adds kazan_compliance_evidence_type_enum DEVICE_POSTURE: evidence Kazan records itself for every
-- check of a managed Mac against the device rules. It cites a device posture snapshot through
-- device_posture_snapshot_id (V1_2_261).
--
-- Alone in its file: a new enum value cannot be used in the transaction that adds it, and
-- V1_2_261 uses it in compliance_evidence_type_ck.

ALTER TYPE kazan_compliance_evidence_type_enum ADD VALUE IF NOT EXISTS 'DEVICE_POSTURE';
