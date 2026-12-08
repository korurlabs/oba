-- Oba Database Schema - Kazan: Create Compliance Assets
-- V1_2_178__Kazan_Create_Compliance_Assets.sql
--
-- kazan.compliance_assets is the asset inventory of an organization: what it
-- protects, such as KAST-03 AKS production cluster. Every asset has a category, an
-- owner (a role, not a person), a location and a classification on confidentiality,
-- integrity and availability, each LOW, MEDIUM or HIGH. The criticality is the
-- median of the three and is derived on every read, never stored.
--
-- Every asset gets a number and a key such as KAST-03, handed out on create from the
-- asset key counter of its organization in kazan.compliance_settings and never
-- reused, as compliance controls do (V1_2_160). The key is the prefix in force at
-- creation, so a later prefix change affects new assets only. An asset that is no
-- longer in use is set to RETIRED with a reason; a check enforces that a retired
-- asset has a reason and an active one none.
--
-- Rows are hard deleted. The counter never goes down, so a number or a key that was
-- handed out is never handed out again. An asset that a risk links to cannot be
-- deleted; the application refuses it.
--
-- version is the optimistic locking counter. Every write of an asset by a client
-- names the version it read, and a write against an older version is refused
-- instead of overwriting a newer change. New assets start at 0.
--
-- kazan.compliance_control_assets is the join table of the many-to-many from a
-- control to the assets it protects; the control owns it. It holds only the pair.
-- The application checks that control and asset belong to the same organization.
--
-- Delete rules:
--   compliance_assets_organization_id_fk ON DELETE CASCADE: deleting an organization
--     deletes its assets.
--   compliance_control_assets_control_id_fk and compliance_control_assets_asset_id_fk
--     ON DELETE CASCADE: deleting a control or an asset deletes its links.
--   compliance_assets_created_by_id_fk and compliance_assets_updated_by_id_fk ON DELETE SET
--     NULL: the rows outlive the users who wrote them.
--
-- Indexes:
--   compliance_assets_organization_id_number_uk and
--     compliance_assets_organization_id_key_uk enforce the unique number and key per
--     organization; the key one also serves the key filter and the organization_id
--     foreign key.
--   compliance_assets_organization_id_status_idx serves the list filtered by status.
--   compliance_control_assets_pk leads with control_id and serves that foreign key.
--   compliance_control_assets_asset_id_idx the asset foreign key and the controls of
--     an asset.
--   compliance_assets_created_by_id_idx and compliance_assets_updated_by_id_idx serve the
--     user foreign keys (SET NULL on user delete).

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_compliance_asset_category_enum AS ENUM ('SOFTWARE', 'THIRD_PARTY_SERVICE', 'INFORMATION',
    'INFRASTRUCTURE', 'ACCOUNT', 'HARDWARE', 'PHYSICAL');
CREATE TYPE kazan_compliance_asset_level_enum AS ENUM ('LOW', 'MEDIUM', 'HIGH');
CREATE TYPE kazan_compliance_asset_status_enum AS ENUM ('ACTIVE', 'RETIRED');

-- =====================================================
-- 2. Alter tables
-- =====================================================

-- asset_key_counter is the last asset number handed out; the application increments
-- it under the settings row lock when it creates an asset.
ALTER TABLE kazan.compliance_settings
    ADD COLUMN asset_key_prefix VARCHAR(10) NOT NULL DEFAULT 'KAST',
    ADD COLUMN asset_key_counter INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT compliance_settings_asset_key_prefix_ck CHECK (asset_key_prefix ~ '^[A-Z][A-Z0-9]{1,9}$'),
    ADD CONSTRAINT compliance_settings_asset_key_counter_ck CHECK (asset_key_counter >= 0);

-- =====================================================
-- 3. Create tables
-- =====================================================

-- The asset inventory: one row per thing the organization protects, the target of risks and controls.
CREATE TABLE kazan.compliance_assets (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- Sequence number per organization from asset_key_counter; never reused, and the key sorts by it.
    number INTEGER NOT NULL,
    -- Readable key such as KAST-03: the prefix in force at creation plus the number.
    key VARCHAR(32) NOT NULL,
    name VARCHAR(255) NOT NULL,
    category kazan_compliance_asset_category_enum NOT NULL,
    -- A role, never a person, so the inventory stays valid when someone changes role.
    owner_role VARCHAR(100) NOT NULL,
    location VARCHAR(500) NULL,
    -- The three classification levels; the criticality is their median, derived on read and never stored.
    confidentiality kazan_compliance_asset_level_enum NOT NULL,
    integrity kazan_compliance_asset_level_enum NOT NULL,
    availability kazan_compliance_asset_level_enum NOT NULL,
    description VARCHAR(20000) NULL,
    status kazan_compliance_asset_status_enum NOT NULL DEFAULT 'ACTIVE',
    -- Why a RETIRED asset left the inventory; null while the asset is ACTIVE.
    retirement_reason VARCHAR(2000) NULL,
    -- Optimistic locking counter: a write naming an older version is refused.
    version BIGINT NOT NULL DEFAULT 0,
    created_by_id UUID NULL,
    updated_by_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_assets_pk PRIMARY KEY (id),
    CONSTRAINT compliance_assets_organization_id_number_uk UNIQUE (organization_id, number),
    CONSTRAINT compliance_assets_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT compliance_assets_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_assets_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_assets_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_assets_number_ck CHECK (number >= 1),
    CONSTRAINT compliance_assets_name_ck CHECK (btrim(name) <> ''),
    CONSTRAINT compliance_assets_owner_role_ck CHECK (btrim(owner_role) <> ''),
    -- A retired asset keeps a non-blank reason; an active asset has none.
    CONSTRAINT compliance_assets_retirement_reason_ck CHECK (
        (status = 'RETIRED' AND retirement_reason IS NOT NULL AND btrim(retirement_reason) <> '')
        OR (status = 'ACTIVE' AND retirement_reason IS NULL))
);

-- Join table of the controls and the assets they protect; the control side owns it.
CREATE TABLE kazan.compliance_control_assets (
    control_id UUID NOT NULL,
    asset_id UUID NOT NULL,
    CONSTRAINT compliance_control_assets_pk PRIMARY KEY (control_id, asset_id),
    CONSTRAINT compliance_control_assets_control_id_fk FOREIGN KEY (control_id) REFERENCES kazan.compliance_controls (id) ON DELETE CASCADE,
    CONSTRAINT compliance_control_assets_asset_id_fk FOREIGN KEY (asset_id) REFERENCES kazan.compliance_assets (id) ON DELETE CASCADE
);

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX compliance_assets_organization_id_status_idx ON kazan.compliance_assets USING btree (organization_id, status);
CREATE INDEX compliance_assets_created_by_id_idx ON kazan.compliance_assets USING btree (created_by_id);
CREATE INDEX compliance_assets_updated_by_id_idx ON kazan.compliance_assets USING btree (updated_by_id);
CREATE INDEX compliance_control_assets_asset_id_idx ON kazan.compliance_control_assets USING btree (asset_id);
