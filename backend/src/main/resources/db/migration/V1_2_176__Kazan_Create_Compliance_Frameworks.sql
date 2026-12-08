-- Oba Database Schema - Kazan: Create Compliance Frameworks
-- V1_2_176__Kazan_Create_Compliance_Frameworks.sql
--
-- kazan.compliance_frameworks and kazan.compliance_requirements hold the frameworks
-- an organization can measure itself against and their requirements, such as
-- ISO/IEC 27001:2022 and its Annex A controls. Both are global: they carry no
-- organization_id, are seeded by migration only and are read-only through the API.
-- A requirement stores its identifier and short title, never the text of the
-- standard, whose publisher holds the copyright. Its description (what it asks) and
-- guidance (how organizations typically meet it) are our own wording, written for
-- any organization. Keys and codes are stored as the framework publishes them and
-- compared with case ignored. Requirements have no position column: their order is
-- the code, compared with the ICU collation kazan.natural_order, which reads the
-- digits in a code as numbers so that A.5.2 sorts before A.5.10.
--
-- kazan.compliance_applicabilities records, per organization and requirement,
-- whether the requirement applies. No row reads as applicable. A requirement that
-- does not apply needs a justification, which a check enforces. A row is created on
-- the first save and kept when the requirement is set back to applicable, so
-- updated_by_id and updated_at show who decided last.
--
-- kazan.compliance_control_requirements is the join table of the many-to-many from a
-- control to the requirements it serves, keyed by the pair. It carries no
-- organization: the control holds it, and the application checks that the control
-- belongs to the organization of the request. Requirement status and readiness are
-- derived from these links and the controls' outcomes on every read and never stored.
--
-- kazan.compliance_controls gains version, the optimistic locking counter. Every
-- write of a control by a client names the version it read, and a write against an
-- older version is refused instead of overwriting a newer change, also a change of
-- the control's requirement links. Existing controls start at 0.
--
-- Delete rules:
--   compliance_requirements_framework_id_fk ON DELETE RESTRICT: a framework with
--     requirements cannot be deleted.
--   compliance_applicabilities_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its applicability rows.
--   compliance_control_requirements_control_id_fk ON DELETE CASCADE: deleting a
--     control, also through its organization, deletes its links.
--   compliance_applicabilities_requirement_id_fk and
--     compliance_control_requirements_requirement_id_fk ON DELETE RESTRICT: a later
--     migration that removes a seeded requirement handles its rows explicitly.
--   compliance_applicabilities_created_by_id_fk and compliance_applicabilities_updated_by_id_fk
--     ON DELETE SET NULL: the rows outlive the users who wrote them.
--
-- Indexes:
--   compliance_frameworks_key_uk                       one framework per key, case ignored; the key filter.
--   compliance_requirements_key_uk                     one requirement per key, case ignored.
--   compliance_requirements_framework_id_code_uk       one requirement per code within a framework, case
--                                                      ignored; serves the framework_id foreign key.
--   compliance_applicabilities_requirement_id_idx      foreign key (RESTRICT on requirement delete).
--   compliance_applicabilities_created_by_id_idx and
--     compliance_applicabilities_updated_by_id_idx     user foreign keys (SET NULL on user delete).
--   compliance_control_requirements_pk                 one link per control and requirement; serves the
--                                                      control_id foreign key.
--   compliance_control_requirements_requirement_id_idx foreign key (RESTRICT on requirement delete) and the
--                                                      links of the requirements for the SoA read.
--   compliance_applicabilities_organization_id_requirement_id_uk
--                                                      one decision per organization and requirement; the
--                                                      conflict target of the save's upsert; serves the
--                                                      organization_id foreign key.

-- =====================================================
-- 1. Create enums and collations
-- =====================================================

CREATE TYPE kazan_compliance_requirement_theme_enum AS ENUM ('ORGANIZATIONAL', 'PEOPLE', 'PHYSICAL', 'TECHNOLOGICAL');

-- Root locale with numeric ordering (kn): runs of digits compare by value.
CREATE COLLATION kazan.natural_order (provider = icu, locale = 'und-u-kn-true');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE kazan.compliance_frameworks (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    key VARCHAR(32) NOT NULL,
    name VARCHAR(255) NOT NULL,
    version VARCHAR(32) NOT NULL,
    publisher VARCHAR(255) NOT NULL,
    description VARCHAR(2000) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_frameworks_pk PRIMARY KEY (id)
);

-- theme is null for a framework whose requirements have no themes.
CREATE TABLE kazan.compliance_requirements (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    framework_id UUID NOT NULL,
    key VARCHAR(64) NOT NULL,
    code VARCHAR(32) COLLATE kazan.natural_order NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,
    guidance TEXT NOT NULL,
    theme kazan_compliance_requirement_theme_enum NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_requirements_pk PRIMARY KEY (id),
    CONSTRAINT compliance_requirements_framework_id_fk FOREIGN KEY (framework_id) REFERENCES kazan.compliance_frameworks (id) ON DELETE RESTRICT
);

CREATE TABLE kazan.compliance_applicabilities (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    requirement_id UUID NOT NULL,
    applicable BOOLEAN NOT NULL,
    justification VARCHAR(2000) NULL,
    created_by_id UUID NULL,
    updated_by_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_applicabilities_pk PRIMARY KEY (id),
    CONSTRAINT compliance_applicabilities_organization_id_requirement_id_uk UNIQUE (organization_id, requirement_id),
    CONSTRAINT compliance_applicabilities_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_applicabilities_requirement_id_fk FOREIGN KEY (requirement_id) REFERENCES kazan.compliance_requirements (id) ON DELETE RESTRICT,
    CONSTRAINT compliance_applicabilities_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_applicabilities_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_applicabilities_justification_ck CHECK (applicable OR (justification IS NOT NULL AND btrim(justification) <> ''))
);

CREATE TABLE kazan.compliance_control_requirements (
    control_id UUID NOT NULL,
    requirement_id UUID NOT NULL,
    CONSTRAINT compliance_control_requirements_pk PRIMARY KEY (control_id, requirement_id),
    CONSTRAINT compliance_control_requirements_control_id_fk FOREIGN KEY (control_id) REFERENCES kazan.compliance_controls (id) ON DELETE CASCADE,
    CONSTRAINT compliance_control_requirements_requirement_id_fk FOREIGN KEY (requirement_id) REFERENCES kazan.compliance_requirements (id) ON DELETE RESTRICT
);

ALTER TABLE kazan.compliance_controls
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX compliance_frameworks_key_uk ON kazan.compliance_frameworks USING btree (lower(key));
CREATE UNIQUE INDEX compliance_requirements_key_uk ON kazan.compliance_requirements USING btree (lower(key));
CREATE UNIQUE INDEX compliance_requirements_framework_id_code_uk ON kazan.compliance_requirements USING btree (framework_id, lower(code));
CREATE INDEX compliance_applicabilities_requirement_id_idx ON kazan.compliance_applicabilities USING btree (requirement_id);
CREATE INDEX compliance_applicabilities_created_by_id_idx ON kazan.compliance_applicabilities USING btree (created_by_id);
CREATE INDEX compliance_applicabilities_updated_by_id_idx ON kazan.compliance_applicabilities USING btree (updated_by_id);
CREATE INDEX compliance_control_requirements_requirement_id_idx ON kazan.compliance_control_requirements USING btree (requirement_id);
