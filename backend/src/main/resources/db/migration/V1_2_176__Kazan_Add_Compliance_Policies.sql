-- Oba Database Schema - Kazan: Add Compliance Policies
-- V1_2_176__Kazan_Add_Compliance_Policies.sql
--
-- kazan.compliance_policies is the policy register of an organization: the written
-- policies that the controls of its ISMS refer to. A policy has a title, an owner
-- role and a body of text, and moves through three statuses. A DRAFT is being
-- written and has no review dates. An ACTIVE policy carries the date it was last
-- reviewed and the date its next review is due, which the application derives from
-- review_interval_months (1 to 36). A RETIRED policy carries the day it was retired
-- and the reason. A check per status group enforces that these dates and the reason
-- are set exactly when the status says so, so the register never shows an active
-- policy without a review date or a draft that claims a review. The owner is a role,
-- not a person.
--
-- Every policy gets a number and a key such as KPOL-07 from the policy key counter of
-- its organization in kazan.compliance_settings, as controls, assets, risks and
-- evidence do. Rows are soft deleted (deleted BOOLEAN, as SoftDeleteBaseEntity maps
-- it). The counter never goes down, and the unique keys on (organization_id, number)
-- and (organization_id, key) include soft deleted rows on purpose, so a number or a
-- key that was handed out is never handed out again and an old reference to KPOL-07
-- can never point to a different policy.
--
-- kazan.compliance_policy_controls is the join table of the many-to-many from a
-- policy to the controls it backs; the policy owns it. It holds only the pair. The
-- application checks that policy and control belong to the same organization.
--
-- version is the optimistic locking counter. Every write of a policy by a client
-- names the version it read, and a write against an older version is refused instead
-- of overwriting a newer change, also a change of the policy's control links, since
-- the policy owns the join table. New policies start at 0.
--
-- Delete rules:
--   compliance_policies_organization_id_fk ON DELETE CASCADE: deleting an organization
--     deletes its policies, soft deleted ones included.
--   compliance_policy_controls_policy_id_fk and compliance_policy_controls_control_id_fk
--     ON DELETE CASCADE: deleting the row of a policy or of a control deletes its links.
--     Policies and controls are soft deleted, so only an organization delete removes
--     one: the links of a soft deleted policy or control stay in the join table and are
--     not read.
--   compliance_policies_created_by_id_fk and compliance_policies_updated_by_id_fk ON
--     DELETE SET NULL: the rows outlive the users who wrote them.
--
-- Indexes:
--   compliance_policies_organization_id_number_uk and
--     compliance_policies_organization_id_key_uk enforce the unique number and key per
--     organization, soft deleted rows included; the key one also serves the key filter
--     and the organization_id foreign key.
--   compliance_policies_organization_id_status_idx serves the list filtered by status.
--   compliance_policies_organization_id_next_review_on_idx serves the list of policies
--     whose review is due, sorted or filtered by next_review_on.
--   compliance_policies_created_by_id_idx and compliance_policies_updated_by_id_idx
--     serve the user foreign keys (SET NULL on user delete).
--   compliance_policy_controls_pk leads with policy_id and serves that foreign key.
--   compliance_policy_controls_control_id_idx the control foreign key and the policies
--     of a control.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_compliance_policy_status_enum AS ENUM ('DRAFT', 'ACTIVE', 'RETIRED');

-- =====================================================
-- 2. Alter tables
-- =====================================================

-- policy_key_counter is the last policy number handed out; the application increments
-- it under the settings row lock when it creates a policy.
ALTER TABLE kazan.compliance_settings
    ADD COLUMN policy_key_prefix VARCHAR(10) NOT NULL DEFAULT 'KPOL',
    ADD COLUMN policy_key_counter INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT compliance_settings_policy_key_prefix_ck CHECK (policy_key_prefix ~ '^[A-Z][A-Z0-9]{1,9}$'),
    ADD CONSTRAINT compliance_settings_policy_key_counter_ck CHECK (policy_key_counter >= 0);

-- =====================================================
-- 3. Create tables
-- =====================================================

-- The policy register: one row per written policy of the organization.
CREATE TABLE kazan.compliance_policies (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    -- Sequence number per organization from policy_key_counter; never reused, soft deleted rows included.
    number INTEGER NOT NULL,
    -- Readable key such as KPOL-07: the prefix in force at creation plus the number.
    key VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    -- A role, never a person, so the register stays valid when someone changes role.
    owner_role VARCHAR(100) NOT NULL,
    body TEXT NOT NULL,
    status kazan_compliance_policy_status_enum NOT NULL,
    -- How often the policy is reviewed, in months.
    review_interval_months SMALLINT NOT NULL,
    -- Review dates: both set for an ACTIVE policy, both null otherwise.
    last_reviewed_on DATE NULL,
    next_review_on DATE NULL,
    -- Retirement day and reason: both set for a RETIRED policy, both null otherwise.
    retired_on DATE NULL,
    retired_reason VARCHAR(2000) NULL,
    -- Optimistic locking counter, bumped by writes of the policy and of its control links.
    version BIGINT NOT NULL DEFAULT 0,
    created_by_id UUID NULL,
    updated_by_id UUID NULL,
    -- Soft delete flag, so a key once handed out keeps pointing to the same policy.
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_policies_pk PRIMARY KEY (id),
    CONSTRAINT compliance_policies_organization_id_number_uk UNIQUE (organization_id, number),
    CONSTRAINT compliance_policies_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT compliance_policies_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_policies_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_policies_updated_by_id_fk FOREIGN KEY (updated_by_id) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_policies_number_ck CHECK (number >= 1),
    CONSTRAINT compliance_policies_title_ck CHECK (btrim(title) <> ''),
    CONSTRAINT compliance_policies_owner_role_ck CHECK (btrim(owner_role) <> ''),
    CONSTRAINT compliance_policies_body_ck CHECK (btrim(body) <> '' AND char_length(body) <= 100000),
    CONSTRAINT compliance_policies_review_interval_months_ck CHECK (review_interval_months BETWEEN 1 AND 36),
    -- Only an active policy is under review, so both review dates exist exactly then.
    CONSTRAINT compliance_policies_review_dates_ck CHECK (
        (status = 'ACTIVE' AND last_reviewed_on IS NOT NULL AND next_review_on IS NOT NULL)
        OR (status <> 'ACTIVE' AND last_reviewed_on IS NULL AND next_review_on IS NULL)),
    -- A retired policy states when and why it was withdrawn; no other policy carries either.
    CONSTRAINT compliance_policies_retirement_ck CHECK (
        (status = 'RETIRED' AND retired_on IS NOT NULL AND retired_reason IS NOT NULL AND btrim(retired_reason) <> '')
        OR (status <> 'RETIRED' AND retired_on IS NULL AND retired_reason IS NULL))
);

-- Join table of a policy and the controls it backs; the policy owns it.
CREATE TABLE kazan.compliance_policy_controls (
    policy_id UUID NOT NULL,
    control_id UUID NOT NULL,
    CONSTRAINT compliance_policy_controls_pk PRIMARY KEY (policy_id, control_id),
    CONSTRAINT compliance_policy_controls_policy_id_fk FOREIGN KEY (policy_id) REFERENCES kazan.compliance_policies (id) ON DELETE CASCADE,
    CONSTRAINT compliance_policy_controls_control_id_fk FOREIGN KEY (control_id) REFERENCES kazan.compliance_controls (id) ON DELETE CASCADE
);

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX compliance_policies_organization_id_status_idx ON kazan.compliance_policies USING btree (organization_id, status);
CREATE INDEX compliance_policies_organization_id_next_review_on_idx ON kazan.compliance_policies USING btree (organization_id, next_review_on);
CREATE INDEX compliance_policies_created_by_id_idx ON kazan.compliance_policies USING btree (created_by_id);
CREATE INDEX compliance_policies_updated_by_id_idx ON kazan.compliance_policies USING btree (updated_by_id);
CREATE INDEX compliance_policy_controls_control_id_idx ON kazan.compliance_policy_controls USING btree (control_id);
