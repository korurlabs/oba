-- Oba Database Schema - Kazan: Create Compliance Frameworks
-- V1_2_165__Kazan_Create_Compliance_Frameworks.sql
--
-- kazan.compliance_frameworks and kazan.compliance_requirements hold the frameworks
-- an organization can measure itself against and their requirements, such as
-- ISO/IEC 27001:2022 and its Annex A controls. Both are global: they carry no
-- organization_id, are seeded by migration only and are read-only through the API.
-- A requirement stores its identifier and short title only, never the text of the
-- standard, whose publisher holds the copyright. Keys and codes are stored as the
-- framework publishes them and compared with case ignored.
--
-- kazan.compliance_applicabilities records, per organization and requirement,
-- whether the requirement applies. No row reads as applicable. A requirement that
-- does not apply needs a justification, which a check enforces. A row is created on
-- the first save and kept when the requirement is set back to applicable, so
-- updated_by and updated_at show who decided last.
--
-- kazan.compliance_control_requirements links the controls of an organization to the
-- requirements they serve. The control is referenced together with its organization
-- through compliance_controls_id_organization_id_uk, so a link can never point to
-- another organization's control. Requirement status and readiness are derived from
-- these links and the controls' outcomes on every read and never stored.
--
-- Delete rules:
--   compliance_requirements_framework_id_fk ON DELETE RESTRICT: a framework with
--     requirements cannot be deleted.
--   compliance_applicabilities_organization_id_fk and
--     compliance_control_requirements_organization_id_fk ON DELETE CASCADE: deleting
--     an organization deletes its applicability rows and links.
--   compliance_control_requirements_control_fk ON DELETE CASCADE: deleting a control
--     deletes its links.
--   compliance_applicabilities_requirement_id_fk and
--     compliance_control_requirements_requirement_id_fk ON DELETE RESTRICT: a later
--     migration that removes a seeded requirement handles its rows explicitly.
--   compliance_applicabilities_created_by_fk, compliance_applicabilities_updated_by_fk
--     and compliance_control_requirements_created_by_fk ON DELETE SET NULL: the rows
--     outlive the users who wrote them.
--
-- Indexes:
--   compliance_frameworks_key_uk                       one framework per key, case ignored; the key filter.
--   compliance_requirements_key_uk                     one requirement per key, case ignored.
--   compliance_requirements_framework_id_code_uk       one requirement per code within a framework, case
--                                                      ignored; serves the framework_id foreign key.
--   compliance_requirements_framework_id_sort_order_uk the document order within a framework.
--   compliance_controls_id_organization_id_uk          target of the composite control foreign key.
--   compliance_applicabilities_requirement_id_idx      foreign key (RESTRICT on requirement delete).
--   compliance_applicabilities_created_by_idx and
--     compliance_applicabilities_updated_by_idx        user foreign keys (SET NULL on user delete).
--   compliance_control_requirements_organization_id_requirement_id_idx
--                                                      the links of an organization for the SoA read;
--                                                      serves the organization_id foreign key.
--   compliance_control_requirements_requirement_id_idx foreign key (RESTRICT on requirement delete).
--   compliance_control_requirements_created_by_idx     user foreign key (SET NULL on user delete).
--   The primary key of compliance_applicabilities covers organization_id, and the one of
--   compliance_control_requirements leads with control_id, the composite control foreign key.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_compliance_requirement_theme_enum AS ENUM ('ORGANIZATIONAL', 'PEOPLE', 'PHYSICAL', 'TECHNOLOGICAL');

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
    code VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    theme kazan_compliance_requirement_theme_enum NULL,
    sort_order INTEGER NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_requirements_pk PRIMARY KEY (id),
    CONSTRAINT compliance_requirements_framework_id_sort_order_uk UNIQUE (framework_id, sort_order),
    CONSTRAINT compliance_requirements_framework_id_fk FOREIGN KEY (framework_id) REFERENCES kazan.compliance_frameworks (id) ON DELETE RESTRICT,
    CONSTRAINT compliance_requirements_sort_order_ck CHECK (sort_order >= 1)
);

ALTER TABLE kazan.compliance_controls
    ADD CONSTRAINT compliance_controls_id_organization_id_uk UNIQUE (id, organization_id);

CREATE TABLE kazan.compliance_applicabilities (
    organization_id UUID NOT NULL,
    requirement_id UUID NOT NULL,
    applicable BOOLEAN NOT NULL,
    justification VARCHAR(2000) NULL,
    created_by UUID NULL,
    updated_by UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_applicabilities_pk PRIMARY KEY (organization_id, requirement_id),
    CONSTRAINT compliance_applicabilities_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_applicabilities_requirement_id_fk FOREIGN KEY (requirement_id) REFERENCES kazan.compliance_requirements (id) ON DELETE RESTRICT,
    CONSTRAINT compliance_applicabilities_created_by_fk FOREIGN KEY (created_by) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_applicabilities_updated_by_fk FOREIGN KEY (updated_by) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_applicabilities_justification_ck CHECK (applicable OR (justification IS NOT NULL AND btrim(justification) <> ''))
);

CREATE TABLE kazan.compliance_control_requirements (
    organization_id UUID NOT NULL,
    control_id UUID NOT NULL,
    requirement_id UUID NOT NULL,
    created_by UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_control_requirements_pk PRIMARY KEY (control_id, requirement_id),
    CONSTRAINT compliance_control_requirements_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_control_requirements_control_fk FOREIGN KEY (control_id, organization_id) REFERENCES kazan.compliance_controls (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT compliance_control_requirements_requirement_id_fk FOREIGN KEY (requirement_id) REFERENCES kazan.compliance_requirements (id) ON DELETE RESTRICT,
    CONSTRAINT compliance_control_requirements_created_by_fk FOREIGN KEY (created_by) REFERENCES shrine.users (id) ON DELETE SET NULL
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX compliance_frameworks_key_uk ON kazan.compliance_frameworks USING btree (lower(key));
CREATE UNIQUE INDEX compliance_requirements_key_uk ON kazan.compliance_requirements USING btree (lower(key));
CREATE UNIQUE INDEX compliance_requirements_framework_id_code_uk ON kazan.compliance_requirements USING btree (framework_id, lower(code));
CREATE INDEX compliance_applicabilities_requirement_id_idx ON kazan.compliance_applicabilities USING btree (requirement_id);
CREATE INDEX compliance_applicabilities_created_by_idx ON kazan.compliance_applicabilities USING btree (created_by);
CREATE INDEX compliance_applicabilities_updated_by_idx ON kazan.compliance_applicabilities USING btree (updated_by);
CREATE INDEX compliance_control_requirements_organization_id_requirement_id_idx ON kazan.compliance_control_requirements USING btree (organization_id, requirement_id);
CREATE INDEX compliance_control_requirements_requirement_id_idx ON kazan.compliance_control_requirements USING btree (requirement_id);
CREATE INDEX compliance_control_requirements_created_by_idx ON kazan.compliance_control_requirements USING btree (created_by);
