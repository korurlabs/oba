-- Oba Database Schema - Kazan: Add Ulak Asset Source
-- V1_2_232__Kazan_Add_Ulak_Asset_Source.sql
--
-- Adds the enum values that make every Mac Ulak manages a discovered compliance asset:
--
--   kazan_compliance_asset_source_enum ULAK: the discovery source that reads the
--     organization's managed Macs through the device domain.
--   kazan_compliance_asset_resource_type_enum ULAK_DEVICE: one Mac, matched across
--     syncs by its serial number as the external id.
--
-- The existing checks of kazan.compliance_assets and kazan.compliance_discovery_sources
-- treat every source but MANUAL alike, so no constraint changes.

ALTER TYPE kazan_compliance_asset_source_enum ADD VALUE IF NOT EXISTS 'ULAK';
ALTER TYPE kazan_compliance_asset_resource_type_enum ADD VALUE IF NOT EXISTS 'ULAK_DEVICE';
