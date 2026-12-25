-- Oba Database Schema - Connect: Create Mail Accounts
-- V1_2_312__Connect_Create_Mail_Accounts.sql
--
-- connect.mail_accounts remembers which accounts on the mail server Oba opened for a user. The server names an
-- account by its address, and an address in Oba can change or go to somebody else. By the stored id the old account
-- is still found and blocked, and nobody is given an account that was opened for another person.
--
-- Why connect: the row is Oba's side of an account in another system, like the other tables of this schema. The app
-- Mail keeps nothing of its own in Oba, so it has no schema.
--
-- mail_domain: the domain of the mailbox, in lower case.
-- account_id: the mail server's own id, which stays the same when the address changes.
--
-- Delete rules:
--   mail_accounts_user_id_fk ON DELETE SET NULL: the account and its mail outlive the user, so the row keeps saying
--     that the account is taken.
--
-- Indexes and constraints:
--   mail_accounts_account_id_uk: an account belongs to one user.
--   mail_accounts_user_id_mail_domain_idx: the accounts of a user at a domain; serves the user_id foreign key.

-- =====================================================
-- 1. Create tables
-- =====================================================

CREATE TABLE connect.mail_accounts (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    mail_domain VARCHAR(253) NOT NULL,
    account_id VARCHAR(64) NOT NULL,
    user_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT mail_accounts_pk PRIMARY KEY (id),
    CONSTRAINT mail_accounts_account_id_uk UNIQUE (account_id),
    CONSTRAINT mail_accounts_user_id_fk FOREIGN KEY (user_id) REFERENCES shrine.users(id) ON DELETE SET NULL
);

-- =====================================================
-- 2. Create indexes
-- =====================================================

CREATE INDEX mail_accounts_user_id_mail_domain_idx ON connect.mail_accounts USING btree (user_id, mail_domain);
