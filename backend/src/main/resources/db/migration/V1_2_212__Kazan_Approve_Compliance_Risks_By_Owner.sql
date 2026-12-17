-- Oba Database Schema - Kazan: Approve Compliance Risks By Owner
-- V1_2_212__Kazan_Approve_Compliance_Risks_By_Owner.sql
--
-- ISO/IEC 27001 6.1.3 f) asks for the risk owners' approval of the risk treatment plan
-- and their acceptance of the residual risk, and ISO/IEC 27000 defines the risk owner
-- as the person with the accountability and authority to manage the risk. The owner
-- approving the risk is therefore the control itself, not a self-approval. Until now
-- the approvers of a risk were free text in approved_by, typed by an administrator or
-- written from the names of a review's participants, so nobody approved for themselves.
-- From now on only the risk owner approves, through the application, and the approver
-- is a member: kazan.compliance_risks.approved_by_id replaces the free text approved_by.
--
-- approved_by_id has no foreign key to shrine.users, like the reviewers and creators of
-- risk reviews (V1_2_200): an approval is an audit record and keeps the id of the member
-- who gave it after that member leaves. The name is read from the identity domain and
-- is absent once the user is gone.
--
-- Backfill: an approval typed by hand was not the owner's own approval, so it does not
-- become one. For every risk with approved_by set, soft deleted ones included, the old
-- text is kept in the review history as a NO_CHANGE review:
--   reviewed_on     approved_on, or the day of the migration when it is null;
--   note            'Approved before owner approval: ' and the old approved_by text;
--   created_by_id   the risk's last editor, or else the earliest joined ACTIVE, live
--                   OWNER of its organization (as in V1_2_209);
--   next_review_on  the risk's next_review_on when it lies after reviewed_on, else
--                   reviewed_on plus one year, since a review plans its next one after it.
-- The review has no reviewer rows: nobody is known to have taken part. The risk's own
-- review dates stay as they were. When such a risk has no last editor and its
-- organization no active OWNER, the migration fails with a message that names the
-- organization rather than invent an author.
--
-- Then every APPROVED risk moves to IN_REVIEW, keeping approved_on, with no approver, so
-- its owner approves it again with the new action. That is the legacy case the approval
-- check now allows: a risk IN_REVIEW with an approval date and no approver.
--
-- Approval check (compliance_risks_approval_ck):
--   APPROVED   approved_on and approved_by_id set;
--   DRAFT      neither;
--   IN_REVIEW  both, neither, or approved_on alone (an approval from before the owner
--              approved risks).

-- =====================================================
-- 1. Add columns
-- =====================================================

ALTER TABLE kazan.compliance_risks
    ADD COLUMN approved_by_id UUID NULL;

-- =====================================================
-- 2. Keep the typed approvals in the review history
-- =====================================================

DO $$
DECLARE
    authorless_organization_id UUID;
BEGIN
    SELECT r.organization_id INTO authorless_organization_id
    FROM kazan.compliance_risks r
    WHERE r.approved_by IS NOT NULL
      AND r.updated_by_id IS NULL
      AND NOT EXISTS (
        SELECT 1 FROM shrine.organization_members m
        WHERE m.organization_id = r.organization_id
          AND m.role = 'OWNER'
          AND m.status = 'ACTIVE'
          AND m.deleted = FALSE)
    LIMIT 1;

    IF authorless_organization_id IS NOT NULL THEN
        RAISE EXCEPTION 'Organization % has approved compliance risks without a last editor and no active OWNER member to record their approval history; make a member OWNER and run the migration again',
            authorless_organization_id;
    END IF;
END $$;

INSERT INTO kazan.compliance_risk_reviews (organization_id, risk_id, reviewed_on, outcome, note, next_review_on,
                                           created_by_id)
SELECT legacy.organization_id,
       legacy.risk_id,
       legacy.reviewed_on,
       'NO_CHANGE'::kazan_compliance_risk_review_outcome_enum,
       'Approved before owner approval: ' || legacy.approved_by,
       CASE
           WHEN legacy.next_review_on > legacy.reviewed_on THEN legacy.next_review_on
           ELSE (legacy.reviewed_on + INTERVAL '1 year')::DATE
       END,
       legacy.created_by_id
FROM (
    SELECT r.organization_id,
           r.id AS risk_id,
           COALESCE(r.approved_on, CURRENT_DATE) AS reviewed_on,
           r.approved_by,
           r.next_review_on,
           COALESCE(r.updated_by_id, (
               SELECT m.user_id FROM shrine.organization_members m
               WHERE m.organization_id = r.organization_id
                 AND m.role = 'OWNER'
                 AND m.status = 'ACTIVE'
                 AND m.deleted = FALSE
               ORDER BY m.created_at ASC, m.id ASC
               LIMIT 1)) AS created_by_id
    FROM kazan.compliance_risks r
    WHERE r.approved_by IS NOT NULL
) legacy;

-- =====================================================
-- 3. Replace the approvers text
-- =====================================================

ALTER TABLE kazan.compliance_risks DROP CONSTRAINT compliance_risks_approval_ck;

-- The owner approves every approved risk again with the new action; the date of the old approval stays visible.
UPDATE kazan.compliance_risks
SET approval = 'IN_REVIEW'
WHERE approval = 'APPROVED';

ALTER TABLE kazan.compliance_risks DROP COLUMN approved_by;

-- The register never shows an approval nobody gave, nor a draft with approval data; a risk under review keeps its
-- last approval, has none, or keeps only the date of an approval from before the owner approved risks.
ALTER TABLE kazan.compliance_risks ADD CONSTRAINT compliance_risks_approval_ck CHECK (
    (approval = 'APPROVED' AND approved_on IS NOT NULL AND approved_by_id IS NOT NULL)
    OR (approval = 'DRAFT' AND approved_on IS NULL AND approved_by_id IS NULL)
    OR (approval = 'IN_REVIEW' AND approved_on IS NULL AND approved_by_id IS NULL)
    OR (approval = 'IN_REVIEW' AND approved_on IS NOT NULL AND approved_by_id IS NOT NULL)
    OR (approval = 'IN_REVIEW' AND approved_on IS NOT NULL AND approved_by_id IS NULL));
