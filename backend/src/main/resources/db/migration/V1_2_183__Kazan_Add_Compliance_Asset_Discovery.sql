-- Oba Database Schema - Kazan: Add Compliance Asset Discovery
-- V1_2_183__Kazan_Add_Compliance_Asset_Discovery.sql
--
-- Kazan finds an organization's cloud assets through its Azure connections and the
-- GitHub App. A find is a row of kazan.compliance_assets with source AZURE or GITHUB
-- and a discovery status; a hand-made asset has source MANUAL and no discovery
-- status. A find waits as NEW for a review that moves it to IN_SCOPE (a real
-- inventory asset with its own key), LINKED (part of another asset) or IGNORED
-- (outside the ISMS scope, with a reason). A find gets no key, owner or C/I/A until it
-- is IN_SCOPE, because a human decides whether it belongs to the inventory and how much
-- it matters. So number, key, owner role and C/I/A become nullable, and a check still
-- requires them for MANUAL and IN_SCOPE assets, the only assets risks and controls may
-- name. A key once handed out is kept when a find goes back to NEW, so a number is
-- never reused.
--
-- The provider columns (resource name, subscription, resource group, region, tags,
-- detail, last seen) are refreshed by every sync; the reviewer's columns (name,
-- location, category, owner, C/I/A, status, discovery status, part-of, review) never
-- are. A find is identified by its type and external id: an Azure resource id
-- lower-cased, a subscription as /subscriptions/{id}, or GitHub's numeric id.
--
-- kazan.compliance_discovery_sources holds the sync state of each source of an
-- organization. A find is missing when its last_seen_at is before the
-- last_succeeded_at of its source; a failed run moves neither, so an outage never
-- makes finds look gone. running_since claims a running sync; a claim older than 15
-- minutes is taken over.
--
-- Delete rules:
--   compliance_assets_part_of_asset_id_fk NO ACTION: the delete of a parent sets its
--     parts back to NEW first. The parent is referenced together with the organization,
--     so a part never crosses organizations.
--   compliance_assets_reviewed_by_id_fk ON DELETE SET NULL: the review outlives the user.
--   compliance_discovery_sources_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its sync state.
--
-- Indexes:
--   compliance_assets_id_organization_id_uk target of the composite part-of foreign key.
--   compliance_assets_organization_id_resource_type_external_id_uk one row per find;
--     the type is part of it because GitHub organization and repository ids come from
--     different number spaces. Serves the sync's lookup.
--   compliance_assets_organization_id_discovery_status_idx the New tab and the counts.
--   compliance_assets_organization_id_part_of_asset_id_idx the parts of an asset and
--     the composite part-of foreign key.
--   compliance_assets_reviewed_by_id_idx serves the user foreign key (SET NULL on user delete).
--   compliance_discovery_sources_organization_id_source_uk one sync state per source of an
--     organization; the conflict target of the claim, and it leads with organization_id
--     for the state list and the cascade.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_compliance_asset_source_enum AS ENUM ('MANUAL', 'AZURE', 'GITHUB');
CREATE TYPE kazan_compliance_asset_discovery_status_enum AS ENUM ('NEW', 'IN_SCOPE', 'LINKED', 'IGNORED');
CREATE TYPE kazan_compliance_asset_resource_type_enum AS ENUM ('AZURE_SUBSCRIPTION', 'AZURE_AKS_CLUSTER',
    'AZURE_CONTAINER_REGISTRY', 'AZURE_KEY_VAULT', 'AZURE_POSTGRESQL_SERVER', 'AZURE_STORAGE_ACCOUNT',
    'GITHUB_ORGANIZATION', 'GITHUB_REPOSITORY');

-- =====================================================
-- 2. Alter tables
-- =====================================================

ALTER TABLE kazan.compliance_assets
    ALTER COLUMN number DROP NOT NULL,
    ALTER COLUMN key DROP NOT NULL,
    ALTER COLUMN owner_role DROP NOT NULL,
    ALTER COLUMN confidentiality DROP NOT NULL,
    ALTER COLUMN integrity DROP NOT NULL,
    ALTER COLUMN availability DROP NOT NULL,
    ADD COLUMN source kazan_compliance_asset_source_enum NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN discovery_status kazan_compliance_asset_discovery_status_enum NULL,
    ADD COLUMN resource_type kazan_compliance_asset_resource_type_enum NULL,
    ADD COLUMN external_id VARCHAR(1024) NULL,
    ADD COLUMN resource_name VARCHAR(255) NULL,
    ADD COLUMN subscription_id UUID NULL,
    ADD COLUMN resource_group VARCHAR(255) NULL,
    ADD COLUMN region VARCHAR(64) NULL,
    ADD COLUMN tags JSONB NULL,
    ADD COLUMN detail VARCHAR(255) NULL,
    ADD COLUMN part_of_asset_id UUID NULL,
    ADD COLUMN review_note VARCHAR(1000) NULL,
    ADD COLUMN reviewed_by_id UUID NULL,
    ADD COLUMN reviewed_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN first_seen_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN last_seen_at TIMESTAMP WITH TIME ZONE NULL,
    ADD CONSTRAINT compliance_assets_id_organization_id_uk UNIQUE (id, organization_id),
    ADD CONSTRAINT compliance_assets_organization_id_resource_type_external_id_uk
        UNIQUE (organization_id, resource_type, external_id),
    ADD CONSTRAINT compliance_assets_part_of_asset_id_fk FOREIGN KEY (part_of_asset_id, organization_id)
        REFERENCES kazan.compliance_assets (id, organization_id),
    ADD CONSTRAINT compliance_assets_reviewed_by_id_fk FOREIGN KEY (reviewed_by_id)
        REFERENCES shrine.users (id) ON DELETE SET NULL,
    ADD CONSTRAINT compliance_assets_keyed_ck CHECK (
        (source <> 'MANUAL' AND discovery_status IS DISTINCT FROM 'IN_SCOPE')
        OR (number IS NOT NULL AND key IS NOT NULL AND owner_role IS NOT NULL
            AND confidentiality IS NOT NULL AND integrity IS NOT NULL AND availability IS NOT NULL)),
    ADD CONSTRAINT compliance_assets_discovery_ck CHECK (
        (source = 'MANUAL') = (discovery_status IS NULL)
        AND (source = 'MANUAL') = (resource_type IS NULL)
        AND (source = 'MANUAL') = (external_id IS NULL)
        AND (source = 'MANUAL') = (first_seen_at IS NULL)
        AND (source = 'MANUAL') = (last_seen_at IS NULL)),
    ADD CONSTRAINT compliance_assets_part_of_ck CHECK (
        COALESCE(discovery_status = 'LINKED', FALSE) = (part_of_asset_id IS NOT NULL)
        AND (part_of_asset_id IS NULL OR part_of_asset_id <> id)),
    ADD CONSTRAINT compliance_assets_review_note_ck CHECK (
        discovery_status IS DISTINCT FROM 'IGNORED' OR (review_note IS NOT NULL AND btrim(review_note) <> ''));

-- =====================================================
-- 3. Create tables
-- =====================================================

CREATE TABLE kazan.compliance_discovery_sources (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    source kazan_compliance_asset_source_enum NOT NULL,
    running_since TIMESTAMP WITH TIME ZONE NULL,
    last_run_at TIMESTAMP WITH TIME ZONE NULL,
    last_succeeded_at TIMESTAMP WITH TIME ZONE NULL,
    last_error VARCHAR(255) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT compliance_discovery_sources_pk PRIMARY KEY (id),
    CONSTRAINT compliance_discovery_sources_organization_id_source_uk UNIQUE (organization_id, source),
    CONSTRAINT compliance_discovery_sources_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_discovery_sources_source_ck CHECK (source <> 'MANUAL')
);

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX compliance_assets_organization_id_discovery_status_idx ON kazan.compliance_assets USING btree (organization_id, discovery_status);
CREATE INDEX compliance_assets_organization_id_part_of_asset_id_idx ON kazan.compliance_assets USING btree (organization_id, part_of_asset_id);
CREATE INDEX compliance_assets_reviewed_by_id_idx ON kazan.compliance_assets USING btree (reviewed_by_id);
