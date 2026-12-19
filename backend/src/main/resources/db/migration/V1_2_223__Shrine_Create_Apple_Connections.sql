-- Oba Database Schema - Shrine: Create Apple Connections
-- V1_2_223__Shrine_Create_Apple_Connections.sql
--
-- shrine.apple_connections holds one organization's Apple credentials for Ulak:
-- the key pairs Ulak generates when the connection is created (device CA,
-- profile signer, FileVault escrow, Apple Business token key) and the values
-- the admin brings from Apple later (the Apple Business server token, the push
-- certificate and its topic). Keeping them per organization in data means a new
-- organization needs no deployment and no organization ever shares a key with
-- another.
--
-- Secrets: every *_key_encrypted column and abm_server_token_encrypted hold
-- AESEncryptionService output, never a plain key or token. Certificates and
-- their *_not_after dates are plain: they are public, and the daily expiry
-- check queries the dates.
--
-- The four generated pairs are NOT NULL: a connection exists only together with
-- its keys, which are made in the create transaction. The Apple Business token,
-- the push certificate, its key, its topic and the key of a push request in
-- progress stay NULL until the admin uploads them. apns_pending_key_encrypted
-- holds the key of a push request whose certificate is not uploaded yet, so a
-- renewal in progress never replaces the working push key.
--
-- status: PENDING (created, the Apple values are missing), CONNECTED (a server
-- token and a push certificate are stored and unexpired) and FAILING (the daily
-- check found an expired value or a refused Apple Business call; last_error
-- holds its error code, never Apple's message).
--
-- No device table references a connection and this table references none: a
-- Mac's connection is the one of its organization.
--
-- Delete rules:
--   apple_connections_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its connection, as it deletes its other rows.
--   apple_connections_created_by_id_fk ON DELETE SET NULL: deleting the user who
--     created the connection keeps the connection.
--
-- Indexes and constraints:
--   apple_connections_organization_id_uk: one connection per organization;
--     serves the organization_id foreign key.
--   apple_connections_created_by_id_idx: the created_by_id foreign key.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_apple_connection_status_enum AS ENUM ('PENDING', 'CONNECTED', 'FAILING');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.apple_connections (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    status shrine_apple_connection_status_enum NOT NULL DEFAULT 'PENDING',
    last_error VARCHAR(1000),
    last_verified_at TIMESTAMP WITH TIME ZONE,
    device_ca_certificate TEXT NOT NULL,
    device_ca_key_encrypted TEXT NOT NULL,
    device_ca_not_after TIMESTAMP WITH TIME ZONE NOT NULL,
    profile_signing_certificate TEXT NOT NULL,
    profile_signing_key_encrypted TEXT NOT NULL,
    profile_signing_not_after TIMESTAMP WITH TIME ZONE NOT NULL,
    filevault_escrow_certificate TEXT NOT NULL,
    filevault_escrow_key_encrypted TEXT NOT NULL,
    filevault_escrow_not_after TIMESTAMP WITH TIME ZONE NOT NULL,
    abm_certificate TEXT NOT NULL,
    abm_key_encrypted TEXT NOT NULL,
    abm_not_after TIMESTAMP WITH TIME ZONE NOT NULL,
    abm_server_token_encrypted TEXT,
    abm_token_not_after TIMESTAMP WITH TIME ZONE,
    apns_certificate TEXT,
    apns_key_encrypted TEXT,
    apns_certificate_not_after TIMESTAMP WITH TIME ZONE,
    apns_topic VARCHAR(255),
    apns_pending_key_encrypted TEXT,
    organization_id UUID NOT NULL,
    created_by_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT apple_connections_pk PRIMARY KEY (id),
    CONSTRAINT apple_connections_organization_id_uk UNIQUE (organization_id),
    CONSTRAINT apple_connections_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations(id) ON DELETE CASCADE,
    CONSTRAINT apple_connections_created_by_id_fk FOREIGN KEY (created_by_id) REFERENCES shrine.users(id) ON DELETE SET NULL
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX apple_connections_created_by_id_idx ON shrine.apple_connections USING btree (created_by_id);
