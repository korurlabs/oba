-- Oba Database Schema - Shrine: Add Device Profile List Enum Values
-- V1_2_264__Shrine_Add_Device_Profile_List_Enum_Values.sql
--
-- A Mac is asked once a day, with the rest of its inventory, which
-- configuration profiles it has installed (the MDM ProfileList command), so
-- the device page can show which of the organization's profiles are missing
-- or outdated on it.
--
-- shrine_device_command_request_type_enum PROFILE_LIST names that command.
-- shrine_device_inventory_kind_enum PROFILE_LIST names the inventory row that
-- keeps the latest answer: only the PayloadIdentifier of each listed profile,
-- never the signer certificates or the payload content the answer also holds.
--
-- Alone in its file: a new enum value cannot be used in the transaction that
-- adds it.

-- =====================================================
-- 1. Alter types
-- =====================================================

ALTER TYPE shrine_device_command_request_type_enum ADD VALUE IF NOT EXISTS 'PROFILE_LIST';
ALTER TYPE shrine_device_inventory_kind_enum ADD VALUE IF NOT EXISTS 'PROFILE_LIST';
