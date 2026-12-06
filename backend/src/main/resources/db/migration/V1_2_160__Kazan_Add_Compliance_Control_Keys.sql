-- Oba Database Schema - Kazan: Add Compliance Control Keys
-- V1_2_160__Kazan_Add_Compliance_Control_Keys.sql
--
-- Every compliance control gets a number and a key such as KCTL-23, handed out on
-- create from a counter of its organization and never reused, as vulnerabilities do
-- (V1_2_151). Until now the key was plain text at the start of the name ("DA-07 No
-- immutable backups"), which nothing enforced and which changed with the category.
--
-- kazan.compliance_settings holds the settings of the Compliance area of one
-- organization, one row per organization: for now the control key prefix and the
-- control key counter. No row reads as prefix KCTL and counter 0; the application
-- creates the row on the first save of the prefix or the first control. The key of
-- a control is the prefix in force at its creation, so a later prefix change affects
-- new controls only, and the counter keeps counting across prefixes. The number in a
-- key has at least two digits, as in vulnerability keys: KCTL-01, KCTL-88, KCTL-100.
--
-- Existing controls are converted in this order:
--   1. The controls of each organization are numbered 1 to N by sort_order, then
--      created_at, then id, and keyed with the default prefix KCTL.
--   2. A leading code of the shape ^[A-Z]{2,3}-[0-9]{2} followed by spaces is
--      stripped from the name; a name without one keeps its name.
--   3. Every whole-word old code in description and expected that names a control
--      of the same organization is replaced with that control's new key. Each text
--      is scanned once from left to right and a replacement is never scanned again,
--      so a new key can never be replaced in turn. A code that two controls of one
--      organization shared names neither of them and stays as it is.
--   4. Every organization with controls gets a settings row whose counter is its
--      highest number, so its next control continues after the existing ones.
--
-- Controls are deleted outright (no soft delete), so the unique keys on
-- (organization_id, number) and (organization_id, key) do not by themselves stop a
-- reuse; the counter does, because it only goes up and a delete never lowers it.
--
-- Delete rules:
--   compliance_settings_organization_id_fk ON DELETE CASCADE: deleting an
--     organization deletes its compliance settings.
--   compliance_settings_created_by_fk and compliance_settings_updated_by_fk
--     ON DELETE SET NULL: the settings outlive the users who saved them.
--
-- Indexes:
--   compliance_controls_organization_id_number_uk and
--     compliance_controls_organization_id_key_uk enforce the unique number and key
--     per organization; leading with organization_id the key one also serves the
--     key filter of the control list.
--   compliance_settings_created_by_idx and compliance_settings_updated_by_idx serve
--     the user foreign keys (SET NULL on user delete).
--   The primary key of compliance_settings covers organization_id.

-- =====================================================
-- 1. Create tables
-- =====================================================

-- One row per organization. control_key_counter is the last control number handed
-- out; the application increments it under a row lock when it creates a control.
CREATE TABLE kazan.compliance_settings (
    organization_id UUID NOT NULL,
    control_key_prefix VARCHAR(10) NOT NULL DEFAULT 'KCTL',
    control_key_counter INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by UUID NULL,
    updated_by UUID NULL,
    CONSTRAINT compliance_settings_pk PRIMARY KEY (organization_id),
    CONSTRAINT compliance_settings_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT compliance_settings_created_by_fk FOREIGN KEY (created_by) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_settings_updated_by_fk FOREIGN KEY (updated_by) REFERENCES shrine.users (id) ON DELETE SET NULL,
    CONSTRAINT compliance_settings_control_key_prefix_ck CHECK (control_key_prefix ~ '^[A-Z][A-Z0-9]{1,9}$'),
    CONSTRAINT compliance_settings_control_key_counter_ck CHECK (control_key_counter >= 0)
);

-- =====================================================
-- 2. Add the number and key columns, nullable until filled
-- =====================================================

ALTER TABLE kazan.compliance_controls
    ADD COLUMN number INTEGER NULL,
    ADD COLUMN key VARCHAR(32) NULL;

-- =====================================================
-- 3. Number the existing controls and record their old codes
-- =====================================================

-- The new number and key of every control, with the code its name started with.
-- Dropped at the end of this migration.
CREATE TEMPORARY TABLE compliance_control_keys AS
SELECT id,
       organization_id,
       ROW_NUMBER() OVER (PARTITION BY organization_id ORDER BY sort_order, created_at, id)::INTEGER AS number,
       substring(name FROM '^([A-Z]{2,3}-[0-9]{2}) +') AS old_code
FROM kazan.compliance_controls;

UPDATE compliance_control_keys SET old_code = NULL
WHERE (organization_id, old_code) IN (
    SELECT organization_id, old_code
    FROM compliance_control_keys
    WHERE old_code IS NOT NULL
    GROUP BY organization_id, old_code
    HAVING COUNT(*) > 1
);

-- =====================================================
-- 4. Set number and key, and strip the code from the name
-- =====================================================

UPDATE kazan.compliance_controls c
SET number = k.number,
    key = 'KCTL-' || lpad(k.number::TEXT, GREATEST(2, length(k.number::TEXT)), '0'),
    name = regexp_replace(c.name, '^[A-Z]{2,3}-[0-9]{2} +', '')
FROM compliance_control_keys k
WHERE k.id = c.id;

-- =====================================================
-- 5. Rewrite old codes in description and expected
-- =====================================================

-- Scans the text once from left to right: each whole-word code is looked up among
-- the old codes of the organization, replaced with the new key when found, and the
-- scan goes on after it, so a written key is never looked at again. The text after
-- a match always starts with a non-word character (the match ends at a word end),
-- so \m never matches falsely at the start of the remaining text.
CREATE FUNCTION pg_temp.compliance_rewrite_control_codes(body TEXT, organization UUID)
RETURNS TEXT
LANGUAGE plpgsql
AS $$
DECLARE
    remaining TEXT := body;
    rewritten TEXT := '';
    parts TEXT[];
    new_key TEXT;
BEGIN
    IF body IS NULL THEN
        RETURN NULL;
    END IF;
    LOOP
        -- parts[1] is the text before the first whole-word code, parts[2] the code.
        parts := regexp_match(remaining, '^(.*?)\m([A-Z]{2,3}-[0-9]{2})\M');
        EXIT WHEN parts IS NULL;
        new_key := NULL;
        SELECT 'KCTL-' || lpad(k.number::TEXT, GREATEST(2, length(k.number::TEXT)), '0') INTO new_key
        FROM compliance_control_keys k
        WHERE k.organization_id = organization AND k.old_code = parts[2];
        rewritten := rewritten || parts[1] || COALESCE(new_key, parts[2]);
        remaining := substr(remaining, length(parts[1]) + length(parts[2]) + 1);
    END LOOP;
    RETURN rewritten || remaining;
END;
$$;

UPDATE kazan.compliance_controls c
SET description = pg_temp.compliance_rewrite_control_codes(c.description, c.organization_id),
    expected = pg_temp.compliance_rewrite_control_codes(c.expected, c.organization_id)
WHERE c.description ~ '\m[A-Z]{2,3}-[0-9]{2}\M'
   OR c.expected ~ '\m[A-Z]{2,3}-[0-9]{2}\M';

DROP FUNCTION pg_temp.compliance_rewrite_control_codes(TEXT, UUID);
DROP TABLE compliance_control_keys;

-- =====================================================
-- 6. Create the settings rows of organizations with controls
-- =====================================================

INSERT INTO kazan.compliance_settings (organization_id, control_key_counter)
SELECT organization_id, MAX(number)
FROM kazan.compliance_controls
GROUP BY organization_id;

-- =====================================================
-- 7. Enforce number and key
-- =====================================================

ALTER TABLE kazan.compliance_controls
    ALTER COLUMN number SET NOT NULL,
    ALTER COLUMN key SET NOT NULL,
    ADD CONSTRAINT compliance_controls_organization_id_number_uk UNIQUE (organization_id, number),
    ADD CONSTRAINT compliance_controls_organization_id_key_uk UNIQUE (organization_id, key),
    ADD CONSTRAINT compliance_controls_number_ck CHECK (number >= 1);

-- =====================================================
-- 8. Create indexes
-- =====================================================

CREATE INDEX compliance_settings_created_by_idx ON kazan.compliance_settings (created_by);
CREATE INDEX compliance_settings_updated_by_idx ON kazan.compliance_settings (updated_by);
