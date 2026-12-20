-- Oba Database Schema - Kazan: Add Expiration Enum Values
-- V1_2_238__Kazan_Add_Expiration_Enum_Values.sql
--
-- Adds the enum values that expiration tickets write:
--
--   kazan_ticket_type_enum EXPIRATION: a ticket that reminds people ahead of an expiry that needs
--     a renewal (a certificate, domain, credential, subscription, licence, contract or warranty).
--     An expiration is an ordinary ticket; its fields are columns of kazan.tickets.
--   shrine_outbox_event_type_enum KAZAN_TICKET_EXPIRATION_EMAIL: the outbox event that sends one
--     expiration reminder email.
--   shrine_notification_email_template_type_enum TICKET_EXPIRATION_REMINDER: the template of that
--     email.
--
-- Alone in their file: a new enum value cannot be used in the transaction that adds it, and
-- V1_2_239 uses the ticket type value in check constraints and a partial index.

ALTER TYPE kazan_ticket_type_enum ADD VALUE IF NOT EXISTS 'EXPIRATION';
ALTER TYPE shrine_outbox_event_type_enum ADD VALUE IF NOT EXISTS 'KAZAN_TICKET_EXPIRATION_EMAIL';
ALTER TYPE shrine_notification_email_template_type_enum ADD VALUE IF NOT EXISTS 'TICKET_EXPIRATION_REMINDER';
