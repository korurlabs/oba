-- Oba Database Schema - Shrine: Create Apple ACME
-- V1_2_226__Shrine_Create_Apple_Acme.sql
--
-- A Mac obtains its identity certificate from the ACME server of its
-- organization's Apple connection (RFC 8555 with device-attest-01). These
-- tables hold that server's state, each row bound to the connection the Mac
-- reached through the {connectionId} of its URLs, and to that connection's
-- organization.
--
-- apple_acme_accounts: one account key a Mac registered (new-account). The key
--   is generated in the Secure Enclave, so each enrollment brings its own; the
--   public JWK is kept to verify every later request (kid), and its RFC 7638
--   thumbprint finds an account that registers again.
-- apple_acme_orders: one certificate order of an account. Every order holds one
--   permanent-identifier, the ClientIdentifier Ulak handed to the Mac at enroll;
--   only its encrypted form is stored, so a read of the database cannot replay
--   it, and enrollment_request_id names the request it resolved to, whose serial
--   is copied. An order has exactly one authorization with one device-attest-01
--   challenge, so both live in the order row and share its id. The attested UDID
--   and the SHA-256 of the attested key are written when the challenge passes;
--   the certificate chain and the PENDING enrollment when the order is issued.
-- apple_acme_nonces: every Replay-Nonce handed out, accepted once and only on
--   the connection it was issued under; a used nonce is deleted.
--
-- Delete rules, all ON DELETE CASCADE: the rows belong to a connection, and a
-- connection is deleted only when its organization has no open enrollment. The
-- composite keys make it impossible for an order to name an account of another
-- connection, or a request or enrollment of another organization.
--
-- Indexes and constraints:
--   apple_connections_id_organization_id_uk: id is already unique; this is the
--     target of the composite connection keys below.
--   apple_acme_accounts_connection_id_jwk_thumbprint_uk: one account per key and
--     connection; the same key on another connection is another account.
--   apple_acme_accounts_id_connection_id_uk: target of the order's account key.
--   apple_acme_orders_issued_ck: an order is VALID exactly when its certificate
--     and enrollment are stored.
--   apple_acme_nonces_nonce_uk: a nonce is looked up by its value alone.
--   *_idx: the foreign keys and cascades; apple_acme_nonces_expires_at_idx serves
--     the removal of expired nonces.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_apple_acme_order_status_enum AS ENUM ('PENDING', 'READY', 'VALID', 'INVALID');

-- =====================================================
-- 2. Create tables
-- =====================================================

ALTER TABLE shrine.apple_connections
    ADD CONSTRAINT apple_connections_id_organization_id_uk UNIQUE (id, organization_id);

CREATE TABLE shrine.apple_acme_accounts (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    connection_id UUID NOT NULL,
    jwk_thumbprint VARCHAR(64) NOT NULL,
    public_jwk TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT apple_acme_accounts_pk PRIMARY KEY (id),
    CONSTRAINT apple_acme_accounts_connection_id_organization_id_fk FOREIGN KEY (connection_id, organization_id)
        REFERENCES shrine.apple_connections (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT apple_acme_accounts_connection_id_jwk_thumbprint_uk UNIQUE (connection_id, jwk_thumbprint),
    CONSTRAINT apple_acme_accounts_id_connection_id_uk UNIQUE (id, connection_id)
);

CREATE TABLE shrine.apple_acme_orders (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    connection_id UUID NOT NULL,
    account_id UUID NOT NULL,
    enrollment_request_id UUID NOT NULL,
    status shrine_apple_acme_order_status_enum NOT NULL DEFAULT 'PENDING',
    client_identifier_encrypted TEXT NOT NULL,
    serial_number VARCHAR(64) NOT NULL,
    challenge_token VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    attested_udid VARCHAR(64) NULL,
    attested_key_sha256 VARCHAR(64) NULL,
    certificate_chain TEXT NULL,
    enrollment_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT apple_acme_orders_pk PRIMARY KEY (id),
    CONSTRAINT apple_acme_orders_connection_id_organization_id_fk FOREIGN KEY (connection_id, organization_id)
        REFERENCES shrine.apple_connections (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT apple_acme_orders_account_id_connection_id_fk FOREIGN KEY (account_id, connection_id)
        REFERENCES shrine.apple_acme_accounts (id, connection_id) ON DELETE CASCADE,
    CONSTRAINT apple_acme_orders_enrollment_request_id_fk FOREIGN KEY (enrollment_request_id, organization_id)
        REFERENCES shrine.device_enrollment_requests (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT apple_acme_orders_enrollment_id_fk FOREIGN KEY (enrollment_id, organization_id)
        REFERENCES shrine.device_enrollments (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT apple_acme_orders_issued_ck CHECK (
        (status = 'VALID' AND certificate_chain IS NOT NULL AND enrollment_id IS NOT NULL)
        OR (status <> 'VALID' AND certificate_chain IS NULL AND enrollment_id IS NULL)
    )
);

CREATE TABLE shrine.apple_acme_nonces (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    connection_id UUID NOT NULL,
    nonce VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT apple_acme_nonces_pk PRIMARY KEY (id),
    CONSTRAINT apple_acme_nonces_connection_id_organization_id_fk FOREIGN KEY (connection_id, organization_id)
        REFERENCES shrine.apple_connections (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT apple_acme_nonces_nonce_uk UNIQUE (nonce)
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX apple_acme_accounts_connection_id_organization_id_idx
    ON shrine.apple_acme_accounts USING btree (connection_id, organization_id);

CREATE INDEX apple_acme_orders_connection_id_organization_id_idx
    ON shrine.apple_acme_orders USING btree (connection_id, organization_id);

CREATE INDEX apple_acme_orders_account_id_idx ON shrine.apple_acme_orders USING btree (account_id);

CREATE INDEX apple_acme_orders_enrollment_request_id_idx ON shrine.apple_acme_orders USING btree (enrollment_request_id);

CREATE INDEX apple_acme_orders_enrollment_id_idx ON shrine.apple_acme_orders USING btree (enrollment_id)
    WHERE enrollment_id IS NOT NULL;

CREATE INDEX apple_acme_nonces_connection_id_organization_id_idx
    ON shrine.apple_acme_nonces USING btree (connection_id, organization_id);

CREATE INDEX apple_acme_nonces_expires_at_idx ON shrine.apple_acme_nonces USING btree (expires_at);
