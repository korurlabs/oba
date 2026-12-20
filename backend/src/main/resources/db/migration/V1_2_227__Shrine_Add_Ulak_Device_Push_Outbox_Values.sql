-- Oba Database Schema - Shrine: Add Ulak Device Push Outbox Values
-- V1_2_227__Shrine_Add_Ulak_Device_Push_Outbox_Values.sql
--
-- Adds the outbox values that wake a Mac after a command is queued for it:
--
--   shrine_outbox_event_type_enum ULAK_DEVICE_PUSH: one MDM push to one enrollment of a Mac.
--   shrine_outbox_target_system_enum APPLE: the Apple Push Notification service, reached with the
--     push certificate of the organization's Apple connection.
--
-- The push is an outbox event so it leaves only after the command's transaction commits. The dead
-- event table shares both enums, so a push that keeps failing is kept there too.

ALTER TYPE shrine_outbox_event_type_enum ADD VALUE IF NOT EXISTS 'ULAK_DEVICE_PUSH';
ALTER TYPE shrine_outbox_target_system_enum ADD VALUE IF NOT EXISTS 'APPLE';
