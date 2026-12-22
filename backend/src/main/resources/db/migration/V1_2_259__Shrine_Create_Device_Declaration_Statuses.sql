-- Oba Database Schema - Shrine: Create Device Declaration Statuses
-- V1_2_259__Shrine_Create_Device_Declaration_Statuses.sql
--
-- A device declaration status row is what one Mac last reported about one of
-- its organization's declarations: whether the declaration is active, whether
-- the Mac found it valid, why not, and which server token it holds. A Mac
-- reports its declarations as one whole list, so each list replaces every row
-- of its device and the table holds the latest state per device and
-- declaration.
--
-- Columns:
--   server_token  the token of the copy the Mac holds; when it differs from
--     the declaration's current token, the Mac has not applied the change yet.
--   reasons  the reasons the Mac gave, as it sent them.
--
-- Delete rules, all ON DELETE CASCADE: a status means nothing without its
-- organization, device or declaration. The composite keys (device_id,
-- organization_id) and (declaration_id, organization_id) make it impossible to
-- file a status under a device or a declaration of another organization.
-- device_declarations_id_organization_id_uk adds nothing to the primary key of
-- device_declarations; it exists only as the target of the second key.
--
-- Indexes: the unique key keeps one row per device and declaration; the three
-- *_idx serve the foreign keys, their cascades and the replacement of a list.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_device_declaration_validity_enum AS ENUM ('VALID', 'INVALID', 'UNKNOWN');

-- =====================================================
-- 2. Alter tables
-- =====================================================

ALTER TABLE shrine.device_declarations
    ADD CONSTRAINT device_declarations_id_organization_id_uk UNIQUE (id, organization_id);

-- =====================================================
-- 3. Create tables
-- =====================================================

CREATE TABLE shrine.device_declaration_statuses (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    device_id UUID NOT NULL,
    declaration_id UUID NOT NULL,
    server_token VARCHAR(64) NOT NULL,
    active BOOLEAN NOT NULL,
    validity shrine_device_declaration_validity_enum NOT NULL,
    reasons JSONB,
    reported_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_declaration_statuses_pk PRIMARY KEY (id),
    CONSTRAINT device_declaration_statuses_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_declaration_statuses_device_id_organization_id_fk FOREIGN KEY (device_id, organization_id)
        REFERENCES shrine.devices (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_declaration_statuses_declaration_id_organization_id_fk
        FOREIGN KEY (declaration_id, organization_id)
        REFERENCES shrine.device_declarations (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT device_declaration_statuses_device_id_declaration_id_uk UNIQUE (device_id, declaration_id)
);

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX device_declaration_statuses_organization_id_idx
    ON shrine.device_declaration_statuses USING btree (organization_id);

CREATE INDEX device_declaration_statuses_device_id_organization_id_idx
    ON shrine.device_declaration_statuses USING btree (device_id, organization_id);

CREATE INDEX device_declaration_statuses_declaration_id_organization_id_idx
    ON shrine.device_declaration_statuses USING btree (declaration_id, organization_id);
