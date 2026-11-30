-- Oba Database Schema - Kazan: Create Vulnerabilities
-- V1_2_145__Kazan_Create_Vulnerabilities.sql
--
-- Every organization keeps one list of vulnerabilities (kazan.vulnerabilities), each
-- with a key such as KVE-01, an impact score from 0.0 to 10.0 and a workflow status.
-- The severity label is not stored: it is derived from the impact score when the
-- row is read, so it can never disagree with the score. Rows are soft deleted
-- (deleted BOOLEAN, as SoftDeleteBaseEntity maps it).
--
-- kazan.vulnerability_settings holds the key prefix and the key counter of one
-- organization, one row per organization. No row reads as prefix KVE and counter 0;
-- the application creates the row on the first save of the prefix or the first
-- vulnerability. The key of a vulnerability is the prefix in force at its creation,
-- so a later prefix change affects new vulnerabilities only, and the counter keeps
-- counting across prefixes.
--
-- The unique keys on (organization_id, number) and (organization_id, key) include
-- soft deleted rows on purpose: a number or a key that was handed out is never
-- reused, so an old reference to KVE-03 can never point to a different vulnerability.
--
-- Delete rules:
--   vulnerabilities_organization_id_fk and vulnerability_settings_organization_id_fk
--     ON DELETE CASCADE: deleting an organization deletes its vulnerabilities and
--     its settings.
--   vulnerabilities_created_by_id_fk ON DELETE SET NULL: the vulnerability outlives
--     its author, so only the author is cleared. A null author is also how a later
--     system actor creates a row.
--   vulnerability_settings_created_by_fk and vulnerability_settings_updated_by_fk
--     ON DELETE SET NULL: the settings outlive the users who saved them.
--
-- Indexes:
--   vulnerabilities_organization_id_number_uk and vulnerabilities_organization_id_key_uk
--     enforce the unique number and key per organization; leading with
--     organization_id they also serve the by-key lookup, the list of an
--     organization's vulnerabilities and the organization foreign key cascade.
--   vulnerabilities_organization_id_status_idx serves the list filtered by status.
--   vulnerabilities_created_by_id_idx and the two vulnerability_settings user indexes
--     serve the user foreign keys (SET NULL on user delete).
--   The primary key of vulnerability_settings covers organization_id.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_vulnerability_status_enum AS ENUM (
    'OPEN',
    'IN_PROGRESS',
    'IN_REVIEW',
    'RESOLVED',
    'RISK_ACCEPTED',
    'NOT_AFFECTED'
);

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kazan.vulnerabilities (
    id UUID NOT NULL,
    organization_id UUID NOT NULL,
    number INTEGER NOT NULL,
    key VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    description VARCHAR(5000) NULL,
    impact_score NUMERIC(3, 1) NOT NULL,
    status kazan_vulnerability_status_enum NOT NULL DEFAULT 'OPEN',
    created_by_id UUID NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT vulnerabilities_pk PRIMARY KEY (id),
    CONSTRAINT vulnerabilities_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT vulnerabilities_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT vulnerabilities_organization_id_number_uk UNIQUE (organization_id, number),
    CONSTRAINT vulnerabilities_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT vulnerabilities_impact_score_ck CHECK (impact_score BETWEEN 0.0 AND 10.0),
    CONSTRAINT vulnerabilities_number_ck CHECK (number >= 1)
);

-- One row per organization. key_counter is the last number handed out; the
-- application increments it under a row lock when it creates a vulnerability.
CREATE TABLE kazan.vulnerability_settings (
    organization_id UUID NOT NULL,
    key_prefix VARCHAR(10) NOT NULL DEFAULT 'KVE',
    key_counter INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by UUID NULL,
    updated_by UUID NULL,
    CONSTRAINT vulnerability_settings_pk PRIMARY KEY (organization_id),
    CONSTRAINT vulnerability_settings_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT vulnerability_settings_created_by_fk FOREIGN KEY (created_by) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT vulnerability_settings_updated_by_fk FOREIGN KEY (updated_by) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT vulnerability_settings_key_prefix_ck CHECK (key_prefix ~ '^[A-Z][A-Z0-9]{1,9}$'),
    CONSTRAINT vulnerability_settings_key_counter_ck CHECK (key_counter >= 0)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX vulnerabilities_organization_id_status_idx ON kazan.vulnerabilities (organization_id, status);
CREATE INDEX vulnerabilities_created_by_id_idx ON kazan.vulnerabilities (created_by_id);
CREATE INDEX vulnerability_settings_created_by_idx ON kazan.vulnerability_settings (created_by);
CREATE INDEX vulnerability_settings_updated_by_idx ON kazan.vulnerability_settings (updated_by);
