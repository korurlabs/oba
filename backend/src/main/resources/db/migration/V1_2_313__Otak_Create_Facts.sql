-- Oba Database Schema - Otak: Create Facts
-- V1_2_313__Otak_Create_Facts.sql
--
-- Adds the facts of an organization to Otak and their versions. A fact is a key
-- with a counter of its versions. A version holds the text, a source, an owner,
-- an end date, whether it is public or internal, and its state: proposed,
-- approved or retired. A change of a fact is a new version of the same key, so
-- earlier texts stay readable.
--
-- The enum types are created in the public schema with an otak_ prefix, as in
-- V1_2_100. end_date is a calendar date (DATE) without a time zone;
-- approved_at and retired_at are instants (TIMESTAMP WITH TIME ZONE). A fact
-- that has ended has no own state: it is read from end_date.
--
-- A key is upper-case letters and digits in groups joined by single hyphens
-- (facts_key_ck). The pattern ends the key at the end of the string, so a
-- trailing line break is refused too. The text holds 1 to 4000 characters and
-- the source 1 to 500.
--
-- The state decides which moments a version has
-- (fact_versions_status_dates_ck): a proposed one has neither, an approved one
-- only approved_at, and a retired one has retired_at and keeps approved_at if
-- it was ever approved. The check reads no user column, because deleting a user
-- clears those.
--
-- Tenant separation: facts_id_organization_id_uk exists only as the target of
-- the composite foreign key of a version, so a version cannot belong to a fact
-- of another organization.
--
-- Delete rules:
--   facts_organization_id_fk ON DELETE CASCADE: deleting an organization
--     deletes its facts, and through them their versions.
--   fact_versions_fact_id_organization_id_fk ON DELETE CASCADE: the versions of
--     a fact are deleted with it.
--   fact_versions_owner_user_id_fk, fact_versions_proposed_by_user_id_fk,
--   fact_versions_approved_by_user_id_fk and
--   fact_versions_retired_by_user_id_fk ON DELETE SET NULL: a version outlives
--     the people it names; only the reference to the deleted user is cleared.
--
-- Indexes:
--   facts_organization_id_key_uk makes a key unique per organization, serves
--     the lookup by key and the organization foreign key with its cascade.
--   fact_versions_fact_id_version_number_uk makes a version number unique per
--     fact and serves the fact foreign key with its cascade.
--   fact_versions_fact_id_approved_uk and fact_versions_fact_id_proposed_uk
--     allow at most one approved and one proposed version per fact, and serve
--     the lookup of that version.
--   fact_versions_organization_id_idx serves the versions of one organization.
--   fact_versions_owner_user_id_idx, fact_versions_proposed_by_user_id_idx,
--   fact_versions_approved_by_user_id_idx and
--   fact_versions_retired_by_user_id_idx serve the user foreign keys and the
--     clearing of the reference when a user is deleted.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE otak_fact_status_enum AS ENUM ('PROPOSED', 'APPROVED', 'RETIRED');
CREATE TYPE otak_fact_visibility_enum AS ENUM ('PUBLIC', 'INTERNAL');

-- =====================================================
-- 2. Create tables
-- =====================================================

-- latest_version_number defaults to 0 because a new fact is inserted with only
-- its organization and key, before its first version.
CREATE TABLE otak.facts (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    key VARCHAR(100) NOT NULL,
    latest_version_number INTEGER NOT NULL DEFAULT 0,
    organization_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT facts_pk PRIMARY KEY (id),
    CONSTRAINT facts_organization_id_key_uk UNIQUE (organization_id, key),
    CONSTRAINT facts_id_organization_id_uk UNIQUE (id, organization_id),
    CONSTRAINT facts_key_ck CHECK ((key ~ '^[A-Z0-9]+(-[A-Z0-9]+)*$')),
    CONSTRAINT facts_latest_version_number_ck CHECK ((latest_version_number >= 0)),
    CONSTRAINT facts_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE
);

CREATE TABLE otak.fact_versions (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    fact_id UUID NOT NULL,
    organization_id UUID NOT NULL,
    version_number INTEGER NOT NULL,
    text TEXT NOT NULL,
    source VARCHAR(500) NOT NULL,
    end_date DATE NOT NULL,
    visibility otak_fact_visibility_enum NOT NULL,
    owner_user_id UUID,
    proposed_by_user_id UUID,
    status otak_fact_status_enum NOT NULL,
    approved_by_user_id UUID,
    approved_at TIMESTAMP WITH TIME ZONE,
    retired_by_user_id UUID,
    retired_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fact_versions_pk PRIMARY KEY (id),
    CONSTRAINT fact_versions_fact_id_version_number_uk UNIQUE (fact_id, version_number),
    CONSTRAINT fact_versions_version_number_ck CHECK ((version_number >= 1)),
    CONSTRAINT fact_versions_text_ck CHECK ((char_length(text) BETWEEN 1 AND 4000)),
    CONSTRAINT fact_versions_source_ck CHECK ((char_length(source) >= 1)),
    CONSTRAINT fact_versions_status_dates_ck CHECK ((
        (status = 'PROPOSED' AND approved_at IS NULL AND retired_at IS NULL)
        OR (status = 'APPROVED' AND approved_at IS NOT NULL AND retired_at IS NULL)
        OR (status = 'RETIRED' AND retired_at IS NOT NULL)
    )),
    CONSTRAINT fact_versions_fact_id_organization_id_fk FOREIGN KEY (fact_id, organization_id) REFERENCES otak.facts(id, organization_id) ON DELETE CASCADE,
    CONSTRAINT fact_versions_owner_user_id_fk FOREIGN KEY (owner_user_id) REFERENCES shrine.users(id) ON DELETE SET NULL,
    CONSTRAINT fact_versions_proposed_by_user_id_fk FOREIGN KEY (proposed_by_user_id) REFERENCES shrine.users(id) ON DELETE SET NULL,
    CONSTRAINT fact_versions_approved_by_user_id_fk FOREIGN KEY (approved_by_user_id) REFERENCES shrine.users(id) ON DELETE SET NULL,
    CONSTRAINT fact_versions_retired_by_user_id_fk FOREIGN KEY (retired_by_user_id) REFERENCES shrine.users(id) ON DELETE SET NULL
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE UNIQUE INDEX fact_versions_fact_id_approved_uk ON otak.fact_versions USING btree (fact_id) WHERE (status = 'APPROVED');
CREATE UNIQUE INDEX fact_versions_fact_id_proposed_uk ON otak.fact_versions USING btree (fact_id) WHERE (status = 'PROPOSED');
CREATE INDEX fact_versions_organization_id_idx ON otak.fact_versions USING btree (organization_id);
CREATE INDEX fact_versions_owner_user_id_idx ON otak.fact_versions USING btree (owner_user_id);
CREATE INDEX fact_versions_proposed_by_user_id_idx ON otak.fact_versions USING btree (proposed_by_user_id);
CREATE INDEX fact_versions_approved_by_user_id_idx ON otak.fact_versions USING btree (approved_by_user_id);
CREATE INDEX fact_versions_retired_by_user_id_idx ON otak.fact_versions USING btree (retired_by_user_id);
