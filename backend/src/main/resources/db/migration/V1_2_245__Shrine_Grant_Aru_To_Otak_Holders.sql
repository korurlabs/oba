-- Oba Database Schema - Shrine: Grant Aru To Otak Holders
-- V1_2_245__Shrine_Grant_Aru_To_Otak_Holders.sql
--
-- Documents moved from Otak to Aru, so everyone who holds OTAK also gets ARU and keeps access to
-- documents. Grants are rows of shrine.organization_app_grants, made to a user or to a group
-- (the EVERYONE group stands for all members of an organization), so each live OTAK grant is
-- copied once with the same organization, user or group, and ARU as the app.
--
-- Only live grants (deleted = FALSE) are copied: a revoked OTAK grant stays revoked for ARU.
-- granted_by_user_id is NULL because the system makes the grant. NOT EXISTS keeps the migration
-- safe when an ARU grant already exists, as the partial unique indexes on live grants would
-- otherwise refuse the row.
--
-- No schema change: the delete rules of V1_2_111 apply unchanged to the new rows.

INSERT INTO shrine.organization_app_grants (organization_id, app, user_id, group_id, granted_by_user_id)
SELECT otak.organization_id, 'ARU', otak.user_id, otak.group_id, NULL
FROM shrine.organization_app_grants otak
WHERE otak.app = 'OTAK'
  AND otak.deleted = FALSE
  AND NOT EXISTS (
      SELECT 1
      FROM shrine.organization_app_grants aru
      WHERE aru.app = 'ARU'
        AND aru.deleted = FALSE
        AND aru.organization_id = otak.organization_id
        AND aru.user_id IS NOT DISTINCT FROM otak.user_id
        AND aru.group_id IS NOT DISTINCT FROM otak.group_id
  );
