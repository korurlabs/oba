-- Oba Database Schema - Connect: Create Schema
-- V1_2_236__Connect_Create_Schema.sql
--
-- Connect owns the connections an organization makes to outside services (Azure, Apple, and later
-- Cloudflare), so their tables live together in their own schema, connect, instead of among the
-- platform tables of shrine. A new kind of connection is created in connect from now on.
--
-- Moved with their rows:
--
--   shrine.azure_connections               -> connect.azure_connections
--   shrine.azure_connection_subscriptions  -> connect.azure_connection_subscriptions
--   shrine.apple_connections               -> connect.apple_connections
--   shrine.apple_acme_accounts             -> connect.apple_acme_accounts
--   shrine.apple_acme_orders               -> connect.apple_acme_orders
--   shrine.apple_acme_nonces               -> connect.apple_acme_nonces
--
-- ALTER TABLE ... SET SCHEMA moves a table with its rows, constraints and indexes, and every
-- foreign key that points at it follows, so no row is copied and no name changes. The enum types
-- live outside both schemas and stay as they are.
--
-- Why the previous release must keep working: the API migrates the database when it starts, and a
-- rolling update starts the new pod before the old one stops, so for a short time the previous
-- release runs on this schema; and Flyway never rolls back, so a rollback runs it on this schema
-- for good. The previous release reads and writes these tables under shrine, and its schema check
-- at start-up would refuse to start without them. The old names therefore stay as views over the
-- moved tables. A view over one table that selects plain columns is automatically updatable in
-- PostgreSQL, so the previous release's INSERT, UPDATE, DELETE and SELECT through the old name
-- reach the same rows the new code reads and writes.
--
-- Left for a later release, once no release before this one is run or rolled back to: drop the
-- six views in shrine.

-- =====================================================
-- 1. Create schema
-- =====================================================

CREATE SCHEMA IF NOT EXISTS connect;

-- =====================================================
-- 2. Move tables
-- =====================================================

ALTER TABLE shrine.azure_connections               SET SCHEMA connect;
ALTER TABLE shrine.azure_connection_subscriptions  SET SCHEMA connect;
ALTER TABLE shrine.apple_connections               SET SCHEMA connect;
ALTER TABLE shrine.apple_acme_accounts             SET SCHEMA connect;
ALTER TABLE shrine.apple_acme_orders               SET SCHEMA connect;
ALTER TABLE shrine.apple_acme_nonces               SET SCHEMA connect;

-- =====================================================
-- 3. Keep the old names for the previous release
-- =====================================================

CREATE VIEW shrine.azure_connections AS SELECT * FROM connect.azure_connections;
CREATE VIEW shrine.azure_connection_subscriptions AS SELECT * FROM connect.azure_connection_subscriptions;
CREATE VIEW shrine.apple_connections AS SELECT * FROM connect.apple_connections;
CREATE VIEW shrine.apple_acme_accounts AS SELECT * FROM connect.apple_acme_accounts;
CREATE VIEW shrine.apple_acme_orders AS SELECT * FROM connect.apple_acme_orders;
CREATE VIEW shrine.apple_acme_nonces AS SELECT * FROM connect.apple_acme_nonces;
