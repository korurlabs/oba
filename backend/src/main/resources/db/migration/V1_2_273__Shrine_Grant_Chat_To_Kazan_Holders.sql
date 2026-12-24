-- Oba Database Schema - Shrine: Grant Chat To Kazan Holders
-- V1_2_273__Shrine_Grant_Chat_To_Kazan_Holders.sql
--
-- Chat moves out of Kazan, so everyone who holds KAZAN also gets CHAT and keeps access to their
-- conversations. Grants are rows of shrine.organization_app_grants, made to a user or to a group
-- (the EVERYONE group stands for all members of an organization), so each live KAZAN grant is
-- copied once with the same organization, user or group, and CHAT as the app.
--
-- Only live grants (deleted = FALSE) are copied: a revoked KAZAN grant stays revoked for CHAT.
-- granted_by_user_id is NULL because the system makes the grant. NOT EXISTS keeps the migration
-- safe when a CHAT grant already exists, as the partial unique indexes on live grants would
-- otherwise refuse the row.
--
-- No schema change: the delete rules of V1_2_111 apply unchanged to the new rows.

INSERT INTO shrine.organization_app_grants (organization_id, app, user_id, group_id, granted_by_user_id)
SELECT kazan.organization_id, 'CHAT', kazan.user_id, kazan.group_id, NULL
FROM shrine.organization_app_grants kazan
WHERE kazan.app = 'KAZAN'
  AND kazan.deleted = FALSE
  AND NOT EXISTS (
      SELECT 1
      FROM shrine.organization_app_grants chat
      WHERE chat.app = 'CHAT'
        AND chat.deleted = FALSE
        AND chat.organization_id = kazan.organization_id
        AND chat.user_id IS NOT DISTINCT FROM kazan.user_id
        AND chat.group_id IS NOT DISTINCT FROM kazan.group_id
  );
