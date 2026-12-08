-- Oba Database Schema - Shrine: Create Key Sequences
-- V1_2_185__Shrine_Create_Key_Sequences.sql
--
-- shrine.key_sequences replaces the key prefix and key counter column pairs of
-- kazan.compliance_settings (control, asset, risk, evidence) and of
-- kazan.vulnerability_settings with one row per organization and kind: the prefix in
-- force and the last number handed out. The kinds are CONTROL, ASSET, RISK, EVIDENCE,
-- POLICY and VULNERABILITY. The policy kind has no old pair; V1_2_184 no longer adds
-- one. No row reads as the default prefix of the kind (KCTL, KAST, KRSK, KEVD, KPOL,
-- KVE) and counter 0; the application creates the row on the first save of the prefix
-- or the first number. The defaults live in the application, not in the database. The
-- key of an entity is the prefix in force at its creation, so a later prefix change
-- affects new entities only, and the counter keeps counting across prefixes.
--
-- The migration runs in one transaction, in this order:
--   1. Both old tables are locked in ACCESS EXCLUSIVE mode. An old application pod that
--      still serves during a rolling deploy cannot hand out a number between the copy
--      and the drop: its create waits, then fails on the dropped table, and its own
--      transaction rolls back, so no number is lost.
--   2. The enum and the table are created.
--   3. Every prefix and counter of the old tables is copied.
--   4. Each counter is raised to the highest number already used for its kind in the
--      entity table of that kind, soft deleted rows included, so a stored counter that
--      lagged behind the data can never hand out a number twice. An organization that
--      has entities but no settings row gets a row with the default prefix.
--      Discovered assets without a number (V1_2_183) are ignored by MAX.
--   5. Both old tables are dropped. They held nothing but the key pairs and audit
--      columns, so neither stays.
--
-- Delete rules:
--   key_sequences_organization_id_fk ON DELETE CASCADE: deleting an organization
--     deletes its key sequences. There are no user columns, so no SET NULL rule: a
--     prefix change is traced in the application log with the user. The application
--     has no delete path for a row, because a deleted row would restart its counter
--     and reuse keys.
--
-- Indexes:
--   key_sequences_organization_id_kind_uk (organization_id, kind) is the one lookup of
--     every claim and prefix read, the target of ON CONFLICT (organization_id, kind),
--     and, leading with organization_id, serves the organization foreign key.
--     No other index exists.

-- =====================================================
-- 1. Lock the old tables
-- =====================================================

LOCK TABLE kazan.compliance_settings, kazan.vulnerability_settings IN ACCESS EXCLUSIVE MODE;

-- =====================================================
-- 2. Create enums
-- =====================================================

CREATE TYPE shrine_key_sequence_kind_enum AS ENUM (
    'CONTROL',
    'ASSET',
    'RISK',
    'EVIDENCE',
    'POLICY',
    'VULNERABILITY'
);

-- =====================================================
-- 3. Create tables
-- =====================================================

-- counter is the last number handed out; the application claims the next one with one
-- upsert that increments it under the row lock of (organization, kind).
CREATE TABLE shrine.key_sequences (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    kind shrine_key_sequence_kind_enum NOT NULL,
    prefix VARCHAR(10) NOT NULL,
    counter INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT key_sequences_pk PRIMARY KEY (id),
    CONSTRAINT key_sequences_organization_id_kind_uk UNIQUE (organization_id, kind),
    CONSTRAINT key_sequences_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT key_sequences_prefix_ck CHECK (prefix ~ '^[A-Z][A-Z0-9]{1,9}$'),
    CONSTRAINT key_sequences_counter_ck CHECK (counter >= 0)
);

-- =====================================================
-- 4. Copy the old prefixes and counters
-- =====================================================

INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter)
SELECT organization_id, 'CONTROL'::shrine_key_sequence_kind_enum, control_key_prefix, control_key_counter
FROM kazan.compliance_settings
UNION ALL
SELECT organization_id, 'ASSET'::shrine_key_sequence_kind_enum, asset_key_prefix, asset_key_counter
FROM kazan.compliance_settings
UNION ALL
SELECT organization_id, 'RISK'::shrine_key_sequence_kind_enum, risk_key_prefix, risk_key_counter
FROM kazan.compliance_settings
UNION ALL
SELECT organization_id, 'EVIDENCE'::shrine_key_sequence_kind_enum, evidence_key_prefix, evidence_key_counter
FROM kazan.compliance_settings
UNION ALL
SELECT organization_id, 'VULNERABILITY'::shrine_key_sequence_kind_enum, key_prefix, key_counter
FROM kazan.vulnerability_settings;

-- =====================================================
-- 5. Raise each counter to the highest number in use
-- =====================================================

INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter)
SELECT organization_id, 'CONTROL'::shrine_key_sequence_kind_enum, 'KCTL', MAX(number)
FROM kazan.compliance_controls
GROUP BY organization_id
HAVING MAX(number) IS NOT NULL
ON CONFLICT (organization_id, kind) DO UPDATE SET counter = GREATEST(key_sequences.counter, EXCLUDED.counter);

INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter)
SELECT organization_id, 'ASSET'::shrine_key_sequence_kind_enum, 'KAST', MAX(number)
FROM kazan.compliance_assets
GROUP BY organization_id
HAVING MAX(number) IS NOT NULL
ON CONFLICT (organization_id, kind) DO UPDATE SET counter = GREATEST(key_sequences.counter, EXCLUDED.counter);

INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter)
SELECT organization_id, 'RISK'::shrine_key_sequence_kind_enum, 'KRSK', MAX(number)
FROM kazan.compliance_risks
GROUP BY organization_id
HAVING MAX(number) IS NOT NULL
ON CONFLICT (organization_id, kind) DO UPDATE SET counter = GREATEST(key_sequences.counter, EXCLUDED.counter);

INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter)
SELECT organization_id, 'EVIDENCE'::shrine_key_sequence_kind_enum, 'KEVD', MAX(number)
FROM kazan.compliance_evidence
GROUP BY organization_id
HAVING MAX(number) IS NOT NULL
ON CONFLICT (organization_id, kind) DO UPDATE SET counter = GREATEST(key_sequences.counter, EXCLUDED.counter);

INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter)
SELECT organization_id, 'POLICY'::shrine_key_sequence_kind_enum, 'KPOL', MAX(number)
FROM kazan.compliance_policies
GROUP BY organization_id
HAVING MAX(number) IS NOT NULL
ON CONFLICT (organization_id, kind) DO UPDATE SET counter = GREATEST(key_sequences.counter, EXCLUDED.counter);

INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter)
SELECT organization_id, 'VULNERABILITY'::shrine_key_sequence_kind_enum, 'KVE', MAX(number)
FROM kazan.vulnerabilities
GROUP BY organization_id
HAVING MAX(number) IS NOT NULL
ON CONFLICT (organization_id, kind) DO UPDATE SET counter = GREATEST(key_sequences.counter, EXCLUDED.counter);

-- =====================================================
-- 6. Drop the old settings tables
-- =====================================================

DROP TABLE kazan.compliance_settings;
DROP TABLE kazan.vulnerability_settings;
