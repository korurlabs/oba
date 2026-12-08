-- Oba Database Schema - Kazan: Link Vulnerabilities To Assets
-- V1_2_188__Kazan_Link_Vulnerabilities_To_Assets.sql
--
-- A vulnerability states which inventory assets it exposes (ISO 27001 A.8.8). The
-- vulnerability owns the link, as a risk owns its asset links.
--
-- Changes:
--   vulnerability_assets new, the join table of a vulnerability and the assets it exposes.
--
-- Delete rules:
--   vulnerability_assets_vulnerability_id_fk and vulnerability_assets_asset_id_fk ON DELETE
--     CASCADE: deleting either side's row deletes its links. Vulnerabilities are soft deleted,
--     so only an organization delete removes one: the links of a soft deleted vulnerability
--     stay in the table and are not read. Deleting an asset removes its links to soft
--     deleted vulnerabilities too.
--
-- Indexes:
--   The primary key leads with vulnerability_id and serves that foreign key.
--   vulnerability_assets_asset_id_idx the foreign key to the other side, the list filter by
--     asset and the vulnerabilities of an asset.

-- =====================================================
-- 1. Create the join table
-- =====================================================

-- Join table of a vulnerability and the assets it exposes; the vulnerability owns it.
CREATE TABLE kazan.vulnerability_assets (
    vulnerability_id UUID NOT NULL,
    asset_id UUID NOT NULL,
    CONSTRAINT vulnerability_assets_pk PRIMARY KEY (vulnerability_id, asset_id),
    CONSTRAINT vulnerability_assets_vulnerability_id_fk FOREIGN KEY (vulnerability_id) REFERENCES kazan.vulnerabilities (id) ON DELETE CASCADE,
    CONSTRAINT vulnerability_assets_asset_id_fk FOREIGN KEY (asset_id) REFERENCES kazan.compliance_assets (id) ON DELETE CASCADE
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX vulnerability_assets_asset_id_idx ON kazan.vulnerability_assets USING btree (asset_id);
