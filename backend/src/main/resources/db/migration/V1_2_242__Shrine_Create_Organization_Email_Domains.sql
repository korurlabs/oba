-- Oba Database Schema - Shrine: Create Organization Email Domains
-- V1_2_242__Shrine_Create_Organization_Email_Domains.sql
--
-- An organization can limit the e-mail domains of the people it invites. The
-- allowed domains are rows of organization_email_domains. No rows means every
-- domain is allowed. guest_email_policy says what a GUEST invitation needs:
-- ANY_DOMAIN (a guest may use any address), ALLOWED_DOMAINS (a guest needs a
-- listed domain too) or NO_GUESTS (guests are not invited at all).
--
-- Existing organizations get ANY_DOMAIN and no domains, so nothing changes for
-- them until an administrator sets a rule.
--
-- Delete rules:
--   organization_email_domains_organization_id_fk ON DELETE CASCADE: deleting
--     an organization deletes its allowed domains, as it already deletes the
--     legal entities that belong to it.
--
-- Indexes and constraints:
--   organization_email_domains_organization_id_domain_uk: a domain is listed
--     once per organization. It starts with organization_id, so it also serves
--     the lookup of one organization's domains and the foreign key cascade, and
--     no separate index on organization_id is made.
--   organization_email_domains_domain_lower_ck: domains are stored in lower
--     case, so the uniqueness and the exact comparison with an address's domain
--     need no lower() at read time.

CREATE TYPE shrine_organization_guest_email_policy_enum AS ENUM ('ANY_DOMAIN', 'ALLOWED_DOMAINS', 'NO_GUESTS');

ALTER TABLE shrine.organizations
    ADD COLUMN guest_email_policy shrine_organization_guest_email_policy_enum NOT NULL DEFAULT 'ANY_DOMAIN';

CREATE TABLE shrine.organization_email_domains (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    domain VARCHAR(253) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT organization_email_domains_pk PRIMARY KEY (id),
    CONSTRAINT organization_email_domains_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT organization_email_domains_organization_id_domain_uk UNIQUE (organization_id, domain),
    CONSTRAINT organization_email_domains_domain_lower_ck CHECK (domain = lower(domain))
);
