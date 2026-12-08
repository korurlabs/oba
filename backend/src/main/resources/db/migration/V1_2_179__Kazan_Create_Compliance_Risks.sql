-- Oba Database Schema - Kazan: Create Compliance Risks
-- V1_2_179__Kazan_Create_Compliance_Risks.sql
--
-- kazan.compliance_risks is the risk register of an organization. Every risk is a
-- scenario on one or more assets, assessed before the organization's own controls:
-- likelihood and impact from 1 to 5, and score = likelihood x impact, a generated
-- column the application never writes. The level of a score (1-5 LOW, 6-10 MEDIUM,
-- 11-15 HIGH, 16-25 CRITICAL) is derived on every read. The residual risk is a level
-- only, null until assessed. The owner is a role, not a person. The approval is DRAFT
-- or APPROVED; an approved risk has a date and its approvers, a draft neither, which
-- a check enforces. The treatment ACCEPTANCE needs a justification, which a check
-- also enforces; a justification is kept when the treatment changes.
--
-- Every risk gets a number and a key such as KRSK-07 from the risk key counter of its
-- organization in kazan.compliance_settings, as controls and assets do. Rows are soft
-- deleted (deleted BOOLEAN, as SoftDeleteBaseEntity maps it), as vulnerabilities are.
-- The counter never goes down, and the unique keys on (organization_id, number) and
-- (organization_id, key) include soft deleted rows on purpose, so a number or a key
-- that was handed out is never handed out again and an old reference to KRSK-07 can
-- never point to a different risk.
--
-- Three join tables hold the many-to-many associations a risk owns: the assets it is
-- a scenario on, the requirements it relates to and the vulnerabilities that make it
-- more likely. Each holds only the pair. The application checks that a linked asset
-- or vulnerability belongs to the risk's organization (requirements are global seed
-- data) and that a risk has at least one asset. An asset that a live risk links to
-- cannot be deleted; the application refuses it.
--
-- version is the optimistic locking counter. Every write of a risk by a client names
-- the version it read, and a write against an older version is refused instead of
-- overwriting a newer change, also a change of the risk's links, since the risk owns
-- the join tables. New risks start at 0.
--
-- Delete rules:
--   compliance_risks_organization_id_fk ON DELETE CASCADE: deleting an organization
--     deletes its risks, soft deleted ones included.
--   compliance_risk_assets_risk_id_fk, compliance_risk_assets_asset_id_fk,
--     compliance_risk_requirements_risk_id_fk, compliance_risk_vulnerabilities_risk_id_fk
--     and compliance_risk_vulnerabilities_vulnerability_id_fk ON DELETE CASCADE:
--     deleting either side's row deletes its links. Risks and vulnerabilities are soft
--     deleted, so only an organization delete removes one: the links of a soft deleted
--     risk or vulnerability stay in the join tables and are not read. Deleting an
--     asset removes its links to soft deleted risks too.
--   compliance_risk_requirements_requirement_id_fk ON DELETE RESTRICT: a later
--     migration that removes a seeded requirement handles its links explicitly.
--   compliance_risks_created_by_id_fk and compliance_risks_updated_by_id_fk ON DELETE SET
--     NULL: the rows outlive the users who wrote them.
--
-- Indexes:
--   compliance_risks_organization_id_number_uk and compliance_risks_organization_id_key_uk
--     enforce the unique number and key per organization, soft deleted rows included;
--     the key one also serves the key filter and the organization_id foreign key.
--   compliance_risks_organization_id_status_idx serves the list filtered by status.
--   The primary key of each join table leads with risk_id and serves that foreign key.
--   compliance_risk_assets_asset_id_idx, compliance_risk_requirements_requirement_id_idx
--     and compliance_risk_vulnerabilities_vulnerability_id_idx the foreign keys to the
--     other side, and the list filters and the risks of an asset or a vulnerability.
--   compliance_risks_created_by_id_idx and compliance_risks_updated_by_id_idx serve the user
--     foreign keys (SET NULL on user delete).

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_compliance_risk_treatment_enum AS ENUM ('REDUCTION', 'AVOIDANCE', 'TRANSFER', 'ACCEPTANCE');
CREATE TYPE kazan_compliance_risk_level_enum AS ENUM ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL');
CREATE TYPE kazan_compliance_risk_status_enum AS ENUM ('OPEN', 'IN_TREATMENT', 'CONTROLLED', 'ACCEPTED');
CREATE TYPE kazan_compliance_risk_approval_enum AS ENUM ('DRAFT', 'APPROVED');

-- =====================================================
-- 2. Alter tables
-- =====================================================

-- risk_key_counter is the last risk number handed out; the application increments it
-- under the settings row lock when it creates a risk.
ALTER TABLE kazan.compliance_settings
    ADD COLUMN risk_key_prefix VARCHAR(10) NOT NULL DEFAULT 'KRSK',
    ADD COLUMN risk_key_counter INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT compliance_settings_risk_key_prefix_ck CHECK (risk_key_prefix ~ '^[A-Z][A-Z0-9]{1,9}$'),
    ADD CONSTRAINT compliance_settings_risk_key_counter_ck CHECK (risk_key_counter >= 0);

-- =====================================================
-- 3. Create tables
-- =====================================================

-- The risk register: one row per risk scenario, assessed before the organization's own controls.
CREATE TABLE kazan.compliance_risks (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- Sequence number per organization from risk_key_counter; never reused, soft deleted rows included.
    number INTEGER NOT NULL,
    -- Readable key such as KRSK-07: the prefix in force at creation plus the number.
    key VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    category VARCHAR(100) NULL,
    description VARCHAR(20000) NULL,
    -- A role, never a person, so the register stays valid when someone changes role.
    owner_role VARCHAR(100) NOT NULL,
    likelihood INTEGER NOT NULL,
    impact INTEGER NOT NULL,
    -- likelihood x impact, kept by the database so it can never disagree with its inputs; the level derives from it.
    score INTEGER GENERATED ALWAYS AS (likelihood * impact) STORED NOT NULL,
    treatment kazan_compliance_risk_treatment_enum NOT NULL,
    treatment_plan VARCHAR(20000) NULL,
    -- The level left after treatment; null until the residual risk is assessed.
    residual_level kazan_compliance_risk_level_enum NULL,
    status kazan_compliance_risk_status_enum NOT NULL,
    approval kazan_compliance_risk_approval_enum NOT NULL,
    -- Approval date and approvers: both set for an APPROVED risk, both null for a DRAFT.
    approved_on DATE NULL,
    approved_by VARCHAR(255) NULL,
    -- Why management accepts the risk; required for ACCEPTANCE and kept when the treatment changes.
    acceptance_justification VARCHAR(2000) NULL,
    -- Optimistic locking counter, bumped by writes of the risk and of its links.
    version BIGINT NOT NULL DEFAULT 0,
    created_by_id UUID NULL,
    updated_by_id UUID NULL,
    -- Soft delete flag, so a key once handed out keeps pointing to the same risk.
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_risks_pk PRIMARY KEY (id),
    CONSTRAINT compliance_risks_organization_id_number_uk UNIQUE (organization_id, number),
    CONSTRAINT compliance_risks_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT compliance_risks_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_risks_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_risks_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_risks_number_ck CHECK (number >= 1),
    CONSTRAINT compliance_risks_title_ck CHECK (btrim(title) <> ''),
    CONSTRAINT compliance_risks_owner_role_ck CHECK (btrim(owner_role) <> ''),
    CONSTRAINT compliance_risks_likelihood_ck CHECK (likelihood BETWEEN 1 AND 5),
    CONSTRAINT compliance_risks_impact_ck CHECK (impact BETWEEN 1 AND 5),
    -- The register never shows an approval nobody gave, nor a draft with approval data.
    CONSTRAINT compliance_risks_approval_ck CHECK (
        (approval = 'APPROVED' AND approved_on IS NOT NULL AND approved_by IS NOT NULL AND btrim(approved_by) <> '')
        OR (approval = 'DRAFT' AND approved_on IS NULL AND approved_by IS NULL)),
    -- Accepting a risk is a management decision, so it must carry its justification.
    CONSTRAINT compliance_risks_acceptance_justification_ck CHECK (
        treatment <> 'ACCEPTANCE'
        OR (acceptance_justification IS NOT NULL AND btrim(acceptance_justification) <> ''))
);

-- Join table of a risk and the assets it is a scenario on; the risk owns it.
CREATE TABLE kazan.compliance_risk_assets (
    risk_id UUID NOT NULL,
    asset_id UUID NOT NULL,
    CONSTRAINT compliance_risk_assets_pk PRIMARY KEY (risk_id, asset_id),
    CONSTRAINT compliance_risk_assets_risk_id_fk FOREIGN KEY (risk_id) REFERENCES kazan.compliance_risks (id) ON DELETE CASCADE,
    CONSTRAINT compliance_risk_assets_asset_id_fk FOREIGN KEY (asset_id) REFERENCES kazan.compliance_assets (id) ON DELETE CASCADE
);

-- Join table of a risk and the framework requirements it relates to; the risk owns it.
CREATE TABLE kazan.compliance_risk_requirements (
    risk_id UUID NOT NULL,
    requirement_id UUID NOT NULL,
    CONSTRAINT compliance_risk_requirements_pk PRIMARY KEY (risk_id, requirement_id),
    CONSTRAINT compliance_risk_requirements_risk_id_fk FOREIGN KEY (risk_id) REFERENCES kazan.compliance_risks (id) ON DELETE CASCADE,
    CONSTRAINT compliance_risk_requirements_requirement_id_fk FOREIGN KEY (requirement_id) REFERENCES kazan.compliance_requirements (id) ON DELETE RESTRICT
);

-- Join table of a risk and the vulnerabilities that make it more likely; the risk owns it.
CREATE TABLE kazan.compliance_risk_vulnerabilities (
    risk_id UUID NOT NULL,
    vulnerability_id UUID NOT NULL,
    CONSTRAINT compliance_risk_vulnerabilities_pk PRIMARY KEY (risk_id, vulnerability_id),
    CONSTRAINT compliance_risk_vulnerabilities_risk_id_fk FOREIGN KEY (risk_id) REFERENCES kazan.compliance_risks (id) ON DELETE CASCADE,
    CONSTRAINT compliance_risk_vulnerabilities_vulnerability_id_fk FOREIGN KEY (vulnerability_id) REFERENCES kazan.vulnerabilities (id) ON DELETE CASCADE
);

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX compliance_risks_organization_id_status_idx ON kazan.compliance_risks USING btree (organization_id, status);
CREATE INDEX compliance_risks_created_by_id_idx ON kazan.compliance_risks USING btree (created_by_id);
CREATE INDEX compliance_risks_updated_by_id_idx ON kazan.compliance_risks USING btree (updated_by_id);
CREATE INDEX compliance_risk_assets_asset_id_idx ON kazan.compliance_risk_assets USING btree (asset_id);
CREATE INDEX compliance_risk_requirements_requirement_id_idx ON kazan.compliance_risk_requirements USING btree (requirement_id);
CREATE INDEX compliance_risk_vulnerabilities_vulnerability_id_idx ON kazan.compliance_risk_vulnerabilities USING btree (vulnerability_id);
