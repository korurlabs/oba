-- Oba Database Schema - Shrine: Create Inbox Notifications
-- V1_2_246__Shrine_Create_Inbox_Notifications.sql
--
-- An inbox notification tells one user, inside one organization, that
-- something in an app needs attention (a ticket assigned, a mention). subject
-- is a copy of the source title taken when the notification is written, and
-- path is the in-app location the notification opens. read_at is null until
-- the recipient reads it.
--
-- Delete rules:
--   inbox_notifications_organization_id_fk ON DELETE CASCADE: notifications
--     have no meaning outside their organization.
--   inbox_notifications_recipient_id_fk ON DELETE CASCADE: a deleted user has
--     no inbox left to read.
--   inbox_notifications_actor_id_fk ON DELETE SET NULL: the notification
--     stays for the recipient when the user who caused it is deleted.
--
-- Indexes:
--   inbox_notifications_recipient_list_idx: the inbox list of a recipient in
--     an organization, newest first; it also serves the recipient foreign key.
--   inbox_notifications_unread_idx: the unread count; partial, because read
--     rows are the majority and never counted.
--   inbox_notifications_organization_id_idx: serves the organization cascade.
--   inbox_notifications_actor_id_idx: serves the actor SET NULL.
--
-- Path check: the path must start with a single slash and contain no
-- backslash, control character or whitespace, because a browser turns
-- "/\host" or a slash followed by a tab into "//host", an open redirect.

-- =====================================================
-- 1. Create enums
-- =====================================================

CREATE TYPE shrine_inbox_notification_app_enum AS ENUM ('KAZAN', 'KAYA', 'KALKAN', 'OTAK');
CREATE TYPE shrine_inbox_notification_kind_enum AS ENUM ('TICKET_ASSIGNED', 'CHAT_MENTION', 'REVIEW_REQUESTED', 'MENTIONED');

-- =====================================================
-- 2. Create tables
-- =====================================================

CREATE TABLE shrine.inbox_notifications (
    id UUID NOT NULL,
    organization_id UUID NOT NULL,
    recipient_id UUID NOT NULL,
    actor_id UUID NULL,
    app shrine_inbox_notification_app_enum NOT NULL,
    kind shrine_inbox_notification_kind_enum NOT NULL,
    subject VARCHAR(300) NOT NULL,
    path VARCHAR(500) NOT NULL,
    read_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT inbox_notifications_pk PRIMARY KEY (id),
    CONSTRAINT inbox_notifications_subject_ck CHECK (char_length(subject) >= 1 AND char_length(subject) <= 300),
    CONSTRAINT inbox_notifications_path_ck CHECK (path ~ '^/[^/\\]' AND path !~ '[[:cntrl:][:space:]\\]'),
    CONSTRAINT inbox_notifications_organization_id_fk FOREIGN KEY (organization_id) REFERENCES shrine.organizations (id) ON DELETE CASCADE,
    CONSTRAINT inbox_notifications_recipient_id_fk FOREIGN KEY (recipient_id) REFERENCES shrine.users (id) ON DELETE CASCADE,
    CONSTRAINT inbox_notifications_actor_id_fk FOREIGN KEY (actor_id) REFERENCES shrine.users (id) ON DELETE SET NULL
);

-- =====================================================
-- 3. Create indexes
-- =====================================================

CREATE INDEX inbox_notifications_recipient_list_idx ON shrine.inbox_notifications (recipient_id, organization_id, created_at DESC, id);
CREATE INDEX inbox_notifications_unread_idx ON shrine.inbox_notifications (recipient_id, organization_id) WHERE read_at IS NULL;
CREATE INDEX inbox_notifications_organization_id_idx ON shrine.inbox_notifications (organization_id);
CREATE INDEX inbox_notifications_actor_id_idx ON shrine.inbox_notifications (actor_id);
