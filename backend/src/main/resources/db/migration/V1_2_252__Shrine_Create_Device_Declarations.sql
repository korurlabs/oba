-- Oba Database Schema - Shrine: Create Device Declarations
-- V1_2_252__Shrine_Create_Device_Declarations.sql
--
-- A device declaration is one declaration of Apple's declarative device management that every
-- managed Mac of an organization receives. A Mac compares the server tokens it holds with the ones
-- the server lists and fetches only the declarations whose token changed, so a stored payload that
-- changes always gets a new server token.
--
-- Columns:
--   identifier  the declaration's Identifier, unique within the organization.
--   type  the declaration's Type, such as com.apple.configuration.softwareupdate.enforcement.specific.
--   payload  the declaration's Payload dictionary.
--   server_token  the token a Mac uses to tell whether its copy is current.
--
-- The type check keeps to the four declaration classes Apple lists (activation, asset,
-- configuration, management), so every stored row falls into one list of declaration-items.
--
-- Delete rules: the organization cascades, as a declaration means nothing without it.
--
-- Indexes:
--   device_declarations_organization_id_identifier_uk serves the organization foreign key and the
--   lookup by identifier.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.device_declarations (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    identifier VARCHAR(255) NOT NULL,
    type VARCHAR(255) NOT NULL,
    payload JSONB NOT NULL,
    server_token VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_declarations_pk PRIMARY KEY (id),
    CONSTRAINT device_declarations_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT device_declarations_organization_id_identifier_uk UNIQUE (organization_id, identifier),
    CONSTRAINT device_declarations_type_ck
        CHECK (type ~ '^com\.apple\.(activation|asset|configuration|management)\.')
);
