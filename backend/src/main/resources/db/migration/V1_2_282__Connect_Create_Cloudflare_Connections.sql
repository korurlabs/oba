-- Oba Database Schema - Connect: Create Cloudflare Connections
-- V1_2_282__Connect_Create_Cloudflare_Connections.sql
--
-- connect.cloudflare_connections links one organization to its Cloudflare Zero
-- Trust account, so Cloudflare can ask Ulak for the posture of the
-- organization's Macs. Cloudflare reaches Ulak's posture API through a
-- Cloudflare Access application with a Service Auth policy, and Access signs
-- every forwarded request with a JWT whose issuer is the team domain and whose
-- audience is the application's AUD tag. The row stores those two public
-- values; the pair tells which organization a posture request is for. No
-- secret is stored.
--
-- team_domain: the Access team domain, such as korur.cloudflareaccess.com, in
--   lower case.
-- aud_tag: the AUD tag of the Access application, 64 lower-case hex characters.
--
-- Delete rules:
--   cloudflare_connections_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its connection, as it deletes its other rows.
--   cloudflare_connections_created_by_id_fk ON DELETE SET NULL: deleting the
--     user who created the connection keeps the connection.
--
-- Indexes and constraints:
--   cloudflare_connections_organization_id_uk: one connection per organization;
--     serves the organization_id foreign key.
--   cloudflare_connections_aud_tag_uk: an Access application belongs to one
--     organization, so a posture request never resolves to two; serves the
--     posture lookup by AUD tag and team domain.
--   cloudflare_connections_created_by_id_idx: the created_by_id foreign key.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE connect.cloudflare_connections (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    team_domain VARCHAR(253) NOT NULL,
    aud_tag VARCHAR(64) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    organization_id UUID NOT NULL,
    created_by_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT cloudflare_connections_pk PRIMARY KEY (id),
    CONSTRAINT cloudflare_connections_organization_id_uk UNIQUE (organization_id),
    CONSTRAINT cloudflare_connections_aud_tag_uk UNIQUE (aud_tag),
    CONSTRAINT cloudflare_connections_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT cloudflare_connections_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users(id) ON DELETE SET NULL
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX cloudflare_connections_created_by_id_idx ON connect.cloudflare_connections USING btree (created_by_id);
