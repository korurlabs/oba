-- Oba Database Schema - Shrine: Add Abm Device Sync
-- V1_2_231__Shrine_Add_Abm_Device_Sync.sql
--
-- Ulak keeps each organization's Macs in step with the device list of its Apple Business (ABM) MDM
-- server and assigns them the enrollment profile, from a scheduled job.
--
-- shrine.apple_connections:
--   abm_device_cursor  Apple's cursor of the device list. It is a position in Apple's list, not a
--       credential, and Apple stops accepting it after seven days, so it is stored plain.
--   abm_devices_fetched  false while the first full read of the list is still in progress; the
--       cursor then continues that read. True once it is complete; the cursor then reads changes.
--   abm_profile_uuid  the enrollment profile Ulak defined at Apple for this connection.
--
-- shrine.devices:
--   abm_assigned_at  when Apple Business assigned the Mac to the MDM server; null for a Mac Apple
--       Business never listed. Only such Macs may be given the enrollment profile.
--   abm_removed_at  when Apple Business removed the Mac from the MDM server; null while listed.
--       The row stays, an enrolled Mac stays managed, and a Mac listed again clears it.
--   abm_profile_uuid  the enrollment profile Apple reports for the Mac.
--   abm_profile_error  the error code of the last failed profile assignment, never Apple's text;
--       null after a success.
--
-- Indexes:
--   devices_abm_profile_pending_idx  the job's read of the listed Macs of one organization; partial,
--       because most rows are not waiting for a profile.

ALTER TABLE shrine.apple_connections
    ADD COLUMN abm_device_cursor TEXT NULL,
    ADD COLUMN abm_devices_fetched BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN abm_profile_uuid VARCHAR(64) NULL;

ALTER TABLE shrine.devices
    ADD COLUMN abm_assigned_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN abm_removed_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN abm_profile_uuid VARCHAR(64) NULL,
    ADD COLUMN abm_profile_error VARCHAR(16) NULL;

CREATE INDEX devices_abm_profile_pending_idx
    ON shrine.devices (organization_id, created_at)
    WHERE deleted = FALSE AND abm_assigned_at IS NOT NULL AND abm_removed_at IS NULL;
