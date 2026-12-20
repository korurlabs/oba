-- Oba Database Schema - Shrine: Add Abm Full Read Marker
-- V1_2_233__Shrine_Add_Abm_Full_Read_Marker.sql
--
-- When Apple stops accepting the device list cursor, the sync reads the whole list again. A full read
-- names only the Macs still listed and reports no removals, so a Mac removed from Ulak's MDM server
-- while the cursor was stale would stay listed in Ulak. The sync therefore remembers when the full
-- read started and when each Mac was last listed; once the full read completes, every Mac not listed
-- since its start is marked removed.
--
-- shrine.apple_connections:
--   abm_full_read_started_at  when the current or last full read of the device list started from the
--       beginning; null before the first one. A full read can span several runs.
--
-- shrine.devices:
--   abm_listed_at  when the device list last named the Mac as listed; null for a Mac it never
--       named since this column exists.

ALTER TABLE shrine.apple_connections
    ADD COLUMN abm_full_read_started_at TIMESTAMP WITH TIME ZONE NULL;

ALTER TABLE shrine.devices
    ADD COLUMN abm_listed_at TIMESTAMP WITH TIME ZONE NULL;
