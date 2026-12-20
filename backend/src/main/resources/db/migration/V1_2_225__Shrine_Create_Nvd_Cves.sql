-- Oba Database Schema - Shrine: Create NVD CVEs
-- V1_2_225__Shrine_Create_Nvd_Cves.sql
--
-- The CVEs NIST's National Vulnerability Database lists for the applications
-- that matter on a Mac, and the versions of each application a CVE affects, so
-- an installed application can be matched to the CVEs its version leaves open.
-- These are public facts, the same for every organization, so the tables carry
-- no organization.
--
-- shrine.nvd_cpe_products maps a macOS bundle id to the CPE vendor and product
-- NVD files the application under. One application can have several CPEs (Zoom
-- was renamed twice in NVD), and every CPE is imported once.
-- cves_modified_through is the end of the last NVD change window imported for
-- the CPE: the next import asks NVD for what changed after it, and NULL means
-- the CPE was never imported.
--
-- shrine.nvd_cves holds one row per CVE: NVD's dates and status, the CVSS base
-- score and severity of the newest CVSS version NVD gives (NULL when it gives
-- none of 3.1, 4.0 and 3.0), and the English description cut to 2000
-- characters.
--
-- shrine.nvd_cve_affected_versions holds the versions of one CPE a CVE
-- affects: either one exact version, or a range bounded by at most one start
-- and one end; a row without any bound means every version. A rejected CVE
-- keeps its row in nvd_cves without affected versions.
--
-- Delete rules: deleting a CVE or a CPE deletes its affected versions
-- (ON DELETE CASCADE); neither is deleted by the application.
--
-- Indexes and constraints:
--   nvd_cpe_products_cpe_vendor_cpe_product_uk: one row per CPE.
--   nvd_cpe_products_bundle_id_idx: the lookup of an installed application.
--   nvd_cves_cve_id_uk: one row per CVE, so a re-import updates it.
--   nvd_cve_affected_versions_version_uk: one row per version or range of a
--     CVE and CPE, NULL bounds compared as equal; serves the nvd_cve_id key.
--   nvd_cve_affected_versions_product_id_idx: the product_id key and the
--     lookup of the CVEs of a CPE.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_nvd_cvss_severity_enum AS ENUM ('NONE', 'LOW', 'MEDIUM', 'HIGH', 'CRITICAL');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.nvd_cpe_products (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    bundle_id VARCHAR(255) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    cpe_vendor VARCHAR(100) NOT NULL,
    cpe_product VARCHAR(100) NOT NULL,
    cves_modified_through TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT nvd_cpe_products_pk PRIMARY KEY (id),
    CONSTRAINT nvd_cpe_products_cpe_vendor_cpe_product_uk UNIQUE (cpe_vendor, cpe_product),
    CONSTRAINT nvd_cpe_products_cpe_vendor_ck CHECK (cpe_vendor ~ '^[a-z0-9][a-z0-9_.-]*$'),
    CONSTRAINT nvd_cpe_products_cpe_product_ck CHECK (cpe_product ~ '^[a-z0-9][a-z0-9_.-]*$')
);

CREATE TABLE shrine.nvd_cves (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    cve_id VARCHAR(32) NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    vuln_status VARCHAR(32) NOT NULL,
    cvss_version VARCHAR(8) NULL,
    cvss_base_score NUMERIC(3, 1) NULL,
    cvss_severity shrine_nvd_cvss_severity_enum NULL,
    description VARCHAR(2000) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT nvd_cves_pk PRIMARY KEY (id),
    CONSTRAINT nvd_cves_cve_id_uk UNIQUE (cve_id),
    CONSTRAINT nvd_cves_cvss_version_ck CHECK (cvss_version IN ('3.1', '4.0', '3.0')),
    CONSTRAINT nvd_cves_cvss_base_score_ck CHECK (cvss_base_score BETWEEN 0 AND 10),
    CONSTRAINT nvd_cves_cvss_complete_ck CHECK (
        (cvss_version IS NULL AND cvss_base_score IS NULL AND cvss_severity IS NULL)
        OR (cvss_version IS NOT NULL AND cvss_base_score IS NOT NULL AND cvss_severity IS NOT NULL))
);

CREATE TABLE shrine.nvd_cve_affected_versions (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    nvd_cve_id UUID NOT NULL,
    product_id UUID NOT NULL,
    exact_version VARCHAR(64) NULL,
    version_start_including VARCHAR(64) NULL,
    version_start_excluding VARCHAR(64) NULL,
    version_end_including VARCHAR(64) NULL,
    version_end_excluding VARCHAR(64) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT nvd_cve_affected_versions_pk PRIMARY KEY (id),
    CONSTRAINT nvd_cve_affected_versions_nvd_cve_id_fk FOREIGN KEY (nvd_cve_id)
        REFERENCES shrine.nvd_cves (id) ON DELETE CASCADE,
    CONSTRAINT nvd_cve_affected_versions_product_id_fk FOREIGN KEY (product_id)
        REFERENCES shrine.nvd_cpe_products (id) ON DELETE CASCADE,
    CONSTRAINT nvd_cve_affected_versions_version_uk UNIQUE NULLS NOT DISTINCT (nvd_cve_id, product_id,
        exact_version, version_start_including, version_start_excluding, version_end_including,
        version_end_excluding),
    CONSTRAINT nvd_cve_affected_versions_one_start_ck CHECK (
        version_start_including IS NULL OR version_start_excluding IS NULL),
    CONSTRAINT nvd_cve_affected_versions_one_end_ck CHECK (
        version_end_including IS NULL OR version_end_excluding IS NULL),
    CONSTRAINT nvd_cve_affected_versions_exact_or_range_ck CHECK (
        exact_version IS NULL OR (version_start_including IS NULL AND version_start_excluding IS NULL
            AND version_end_including IS NULL AND version_end_excluding IS NULL))
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX nvd_cpe_products_bundle_id_idx ON shrine.nvd_cpe_products USING btree (bundle_id);

CREATE INDEX nvd_cve_affected_versions_product_id_idx ON shrine.nvd_cve_affected_versions USING btree (product_id);

-- =====================================================
-- 4. Seed the applications
-- =====================================================

-- Browsers and the common developer and collaboration tools, each under the
-- CPE NVD's own CVE configurations use. Slack's desktop app is missing: NVD
-- files no CVE under a CPE of it.
INSERT INTO shrine.nvd_cpe_products (bundle_id, display_name, cpe_vendor, cpe_product) VALUES
    ('com.google.Chrome', 'Google Chrome', 'google', 'chrome'),
    ('org.mozilla.firefox', 'Firefox', 'mozilla', 'firefox'),
    ('com.microsoft.edgemac', 'Microsoft Edge', 'microsoft', 'edge_chromium'),
    ('com.microsoft.edgemac', 'Microsoft Edge', 'microsoft', 'edge'),
    ('com.brave.Browser', 'Brave', 'brave', 'brave'),
    ('com.apple.Safari', 'Safari', 'apple', 'safari'),
    ('us.zoom.xos', 'Zoom', 'zoom', 'workplace_desktop'),
    ('us.zoom.xos', 'Zoom', 'zoom', 'workplace'),
    ('us.zoom.xos', 'Zoom', 'zoom', 'meetings'),
    ('com.microsoft.teams2', 'Microsoft Teams', 'microsoft', 'teams'),
    ('com.microsoft.VSCode', 'Visual Studio Code', 'microsoft', 'visual_studio_code'),
    ('com.docker.docker', 'Docker Desktop', 'docker', 'desktop'),
    ('com.googlecode.iterm2', 'iTerm2', 'iterm2', 'iterm2'),
    ('com.1password.1password', '1Password', '1password', '1password');
