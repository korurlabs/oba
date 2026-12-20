-- Oba Database Schema - Shrine: Create Apple Security Releases
-- V1_2_224__Shrine_Create_Apple_Security_Releases.sql
--
-- The macOS security releases Apple publishes and the CVEs each one fixes.
-- These are public facts, the same for every organization, so the tables carry
-- no organization. A release is known by its product version. build_version
-- (the name sw_vers uses) is filled while Apple's update feed still lists the
-- release, and stays NULL for an older one. advisory_url is Apple's security
-- notes page of the release, NULL when Apple published no CVE entries for it.
-- cves_imported_at is the last time the notes page was read. Apple keeps adding
-- entries to the notes of a release for months, so the notes of a recent release
-- are read again after a while, and only the CVEs not stored yet are added.
--
-- The release index serves the releases whose notes are to be read, never read
-- first and then the ones read longest ago; the CVE index serves the lookup of
-- the releases that fix a CVE.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE shrine.apple_security_releases (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    product_version VARCHAR(16) NOT NULL,
    major_version INTEGER NOT NULL,
    build_version VARCHAR(16) NULL,
    release_date DATE NOT NULL,
    advisory_url VARCHAR(255) NULL,
    cves_imported_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT apple_security_releases_pk PRIMARY KEY (id),
    CONSTRAINT apple_security_releases_product_version_uk UNIQUE (product_version),
    CONSTRAINT apple_security_releases_major_version_ck CHECK (major_version > 0)
);

CREATE TABLE shrine.apple_security_release_cves (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    release_id UUID NOT NULL,
    cve_id VARCHAR(32) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT apple_security_release_cves_pk PRIMARY KEY (id),
    CONSTRAINT apple_security_release_cves_release_id_fk FOREIGN KEY (release_id)
        REFERENCES shrine.apple_security_releases (id) ON DELETE CASCADE,
    CONSTRAINT apple_security_release_cves_release_id_cve_id_uk UNIQUE (release_id, cve_id)
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX apple_security_releases_notes_to_read_idx
    ON shrine.apple_security_releases USING btree (cves_imported_at ASC NULLS FIRST, release_date DESC)
    WHERE advisory_url IS NOT NULL;

CREATE INDEX apple_security_release_cves_cve_id_idx ON shrine.apple_security_release_cves USING btree (cve_id);
