-- Oba Database Schema - Shrine Add Agent Owner And Member Github Login
-- V1_2_146__Shrine_Add_Agent_Owner_And_Member_Github_Login.sql
--
-- Adds two optional links. shrine.users.agent_owner_user_id is the person an
-- agent works for and who is responsible for it; it is set only on an AGENT
-- row. shrine.organization_members.github_login is the GitHub account that a
-- person uses inside one organization, set by an administrator of that
-- organization. Both are NULL on every existing row, so agents that already
-- exist keep working without an owner.
--
-- The login belongs to the membership and not to the user because anyone can
-- create an organization and become its owner. A login stored once per user
-- would let the administrator of any organization claim the GitHub identity
-- of a person who works elsewhere. Stored per membership, the statement of an
-- administrator counts only inside the organization they administer, and a
-- lookup of a login names the organization it is looked up in.
--
-- Whether an agent of a given flow must have an owner is a rule of the
-- application, not of the database, which is why the column stays nullable.
-- That the member who carries a login is a person (kind HUMAN) and not an
-- agent is also a rule of the application: a CHECK cannot compare a column
-- with a column of another table.
--
-- Delete rules:
--   agent_owner_user_id ON DELETE SET NULL: the agent outlives its owner and
--                       is then ownerless until an administrator assigns a
--                       new one.
--   github_login        no key; the value stays on a membership that is
--                       marked deleted, but it is freed for reuse at once,
--                       because the unique index covers live memberships
--                       only.
--
-- Checks:
--   users_agent_owner_user_id_ck  an owner can only be stored on an AGENT row.
--
-- Indexes:
--   users_agent_owner_user_id_idx
--       foreign key, and the lookup of the agents of one person.
--   organization_members_organization_id_github_login_uk
--       one member per GitHub login inside an organization, ignoring case.
--       Partial: only rows with a login, and only live memberships
--       (deleted = FALSE, the same predicate as the unique index on
--       (organization_id, user_id)), so a removed member releases the login.
--       It serves the lookup of a member by the login GitHub reports.

-- =====================================================
-- 1. Add columns
-- =====================================================

ALTER TABLE shrine.users
    ADD COLUMN agent_owner_user_id UUID;

ALTER TABLE shrine.organization_members
    ADD COLUMN github_login VARCHAR(100);

-- =====================================================
-- 2. Add constraints
-- =====================================================

ALTER TABLE shrine.users
    ADD CONSTRAINT users_agent_owner_user_id_fk FOREIGN KEY (agent_owner_user_id) REFERENCES shrine.users(id) ON DELETE SET NULL,
    ADD CONSTRAINT users_agent_owner_user_id_ck CHECK (agent_owner_user_id IS NULL OR kind = 'AGENT');

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX users_agent_owner_user_id_idx ON shrine.users USING btree (agent_owner_user_id);
CREATE UNIQUE INDEX organization_members_organization_id_github_login_uk
    ON shrine.organization_members USING btree (organization_id, lower(github_login))
    WHERE github_login IS NOT NULL AND deleted = FALSE;
