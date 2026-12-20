-- Oba Database Schema - Kazan: Create Ticket Expirations
-- V1_2_239__Kazan_Create_Ticket_Expirations.sql
--
-- An expiration is an ordinary Kazan ticket of type EXPIRATION: its fields are columns of
-- kazan.tickets (expiration_type, expires_at, expiration_first_reminder_days,
-- expiration_renewal_months, expiration_asset_id, expiration_previous_ticket_id). There is no
-- expirations table. A daily job emails the people of an open expiration ticket at fixed steps
-- before expires_at; each email sent is a row of kazan.ticket_expiration_reminders, whose unique
-- key lets every step go out once per recipient and expiry, also after a restart or when two
-- instances run the job. A changed expiry is a new expires_at and is reminded about again.
--
-- Expiration types (kazan_ticket_expiration_type_enum): CERTIFICATE, DOMAIN, CREDENTIAL,
-- SUBSCRIPTION, LICENSE, CONTRACT, WARRANTY and OTHER, so the renewal work can be told apart.
--
-- Check constraints on kazan.tickets:
--   tickets_expiration_type_ck: a ticket of type EXPIRATION has its expiration type, its expiry
--     and its first reminder all set; every other ticket has none of them.
--   tickets_expiration_fields_ck: the renewal interval, the asset and the previous ticket are null
--     on every ticket that is not of type EXPIRATION.
--   tickets_expiration_first_reminder_days_ck: the first reminder goes out 1 to 365 days ahead.
--   tickets_expiration_renewal_months_ck: a renewal repeats every 1 to 120 months; null is a
--     one-off expiry.
--
-- Check constraints on kazan.ticket_expiration_reminders:
--   ticket_expiration_reminders_lead_days_ck: a step is 0 days (the expiry day) or more ahead.
--
-- Delete rules:
--   tickets_expiration_asset_id_fk ON DELETE SET NULL: the asset is a pointer only; hard deleting
--     it leaves the ticket and its expiry in place.
--   tickets_expiration_previous_ticket_id_fk ON DELETE SET NULL: hard deleting a finished
--     expiration ticket leaves its successor in place with no predecessor.
--   the three foreign keys of ticket_expiration_reminders ON DELETE CASCADE: a reminder record
--     means nothing without its organization, its ticket or its recipient.
--
-- Indexes:
--   tickets_expiration_expires_at_idx: the daily job reads the open, live expiration tickets in
--     order of expiry; partial, every other ticket leaves expires_at null.
--   tickets_expiration_asset_id_idx: the asset foreign key; partial, most tickets leave it null.
--   tickets_expiration_previous_ticket_id_uk: one live successor per ticket, the backstop of two
--     completions racing; it also serves the foreign key check.
--   ticket_expiration_reminders_uk: one email per ticket, expiry, step and recipient; it leads
--     with ticket_id, so it also serves the ticket foreign key and the reminders read of a ticket.
--   ticket_expiration_reminders_organization_id_idx and _recipient_id_idx: the other two foreign
--     keys.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE kazan_ticket_expiration_type_enum AS ENUM (
    'CERTIFICATE', 'DOMAIN', 'CREDENTIAL', 'SUBSCRIPTION', 'LICENSE', 'CONTRACT', 'WARRANTY', 'OTHER');

-- =====================================================
-- 2. Alter tables
-- =====================================================

-- The expiration fields of a ticket. All null unless the ticket is of type EXPIRATION.
ALTER TABLE kazan.tickets
    ADD COLUMN expiration_type kazan_ticket_expiration_type_enum NULL,
    -- The moment the thing expires; a day picked in the app is the end of that day in the viewer's zone.
    ADD COLUMN expires_at TIMESTAMP WITH TIME ZONE NULL,
    -- Days before expires_at that the first reminder goes out.
    ADD COLUMN expiration_first_reminder_days INTEGER NULL,
    -- Months from one expiry to the next after a renewal; null is a one-off expiry.
    ADD COLUMN expiration_renewal_months INTEGER NULL,
    -- The compliance asset that expires; optional.
    ADD COLUMN expiration_asset_id UUID NULL,
    -- The finished expiration ticket this one succeeds; set only on a successor.
    ADD COLUMN expiration_previous_ticket_id UUID NULL,
    ADD CONSTRAINT tickets_expiration_asset_id_fk FOREIGN KEY (expiration_asset_id) REFERENCES kazan.compliance_assets (id) ON DELETE SET NULL,
    ADD CONSTRAINT tickets_expiration_previous_ticket_id_fk FOREIGN KEY (expiration_previous_ticket_id) REFERENCES kazan.tickets (id) ON DELETE SET NULL,
    ADD CONSTRAINT tickets_expiration_type_ck CHECK (
        (type = 'EXPIRATION'
            AND expiration_type IS NOT NULL AND expires_at IS NOT NULL AND expiration_first_reminder_days IS NOT NULL)
        OR (type <> 'EXPIRATION'
            AND expiration_type IS NULL AND expires_at IS NULL AND expiration_first_reminder_days IS NULL)),
    ADD CONSTRAINT tickets_expiration_fields_ck CHECK (type = 'EXPIRATION' OR (
        expiration_renewal_months IS NULL AND expiration_asset_id IS NULL AND expiration_previous_ticket_id IS NULL)),
    ADD CONSTRAINT tickets_expiration_first_reminder_days_ck CHECK (expiration_first_reminder_days IS NULL OR expiration_first_reminder_days BETWEEN 1 AND 365),
    ADD CONSTRAINT tickets_expiration_renewal_months_ck CHECK (expiration_renewal_months IS NULL OR expiration_renewal_months BETWEEN 1 AND 120);

-- =====================================================
-- 3. Create tables
-- =====================================================

-- One reminder email sent to one person about one expiry of an expiration ticket, at one step.
CREATE TABLE kazan.ticket_expiration_reminders (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    recipient_id UUID NOT NULL,
    -- The expiry the email was about, so a changed expiry is reminded about again.
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    -- The step of the email: days before the expiry, 0 on the expiry day.
    lead_days INTEGER NOT NULL,
    -- The moment the email was queued.
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ticket_expiration_reminders_pk PRIMARY KEY (id),
    CONSTRAINT ticket_expiration_reminders_organization_id_fk FOREIGN KEY (organization_id)
        REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT ticket_expiration_reminders_ticket_id_fk FOREIGN KEY (ticket_id)
        REFERENCES kazan.tickets (id) ON DELETE CASCADE,
    CONSTRAINT ticket_expiration_reminders_recipient_id_fk FOREIGN KEY (recipient_id)
        REFERENCES shrine.users (id) ON DELETE CASCADE,
    CONSTRAINT ticket_expiration_reminders_lead_days_ck CHECK (lead_days >= 0),
    CONSTRAINT ticket_expiration_reminders_uk UNIQUE (ticket_id, expires_at, lead_days, recipient_id)
);

-- =====================================================
-- 4. Create indexes
-- =====================================================

CREATE INDEX tickets_expiration_expires_at_idx ON kazan.tickets USING btree (expires_at) WHERE type = 'EXPIRATION' AND deleted = FALSE AND status <> 'DONE';
CREATE INDEX tickets_expiration_asset_id_idx ON kazan.tickets USING btree (expiration_asset_id) WHERE expiration_asset_id IS NOT NULL;
CREATE UNIQUE INDEX tickets_expiration_previous_ticket_id_uk ON kazan.tickets USING btree (expiration_previous_ticket_id) WHERE expiration_previous_ticket_id IS NOT NULL AND deleted = FALSE;

CREATE INDEX ticket_expiration_reminders_organization_id_idx ON kazan.ticket_expiration_reminders USING btree (organization_id);
CREATE INDEX ticket_expiration_reminders_recipient_id_idx ON kazan.ticket_expiration_reminders USING btree (recipient_id);
