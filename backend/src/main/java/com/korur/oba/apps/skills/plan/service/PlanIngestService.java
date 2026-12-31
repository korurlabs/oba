package com.korur.oba.apps.skills.plan.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.ingest.dto.request.IngestPlanRequest;
import com.korur.oba.apps.skills.session.entity.Session;

/**
 * The plan write path of a recorder batch. Every method joins the ingest transaction, so a refused
 * batch stores no plan.
 */
public interface PlanIngestService {

    /**
     * Stores the plans of a batch. A SPEC plan is found by the session's repository and its path,
     * shared by every session that writes the file; a SESSION plan by its session. A missing plan is
     * created. A capture whose content hash equals the latest version's, or that is older than the
     * latest version, adds nothing. Otherwise it is the plan's next version: the title, latest
     * session, user and change time follow it, and the review state returns to OPEN. A SPEC plan
     * keeps the pack it names, and takes its feature from the planning handoffs the session holds.
     * An agent's session adds no version to a SPEC plan of another user and changes nothing on it.
     *
     * @param session the session of the batch, locked by the session ingest
     * @param plans   the plans of the batch in capture order, already validated; null for none
     */
    void storePlans(Session session, List<IngestPlanRequest> plans);

    /**
     * Links SPEC plans to the feature of a planning handoff. When the handoff is a
     * feature/planning.md file whose content names the path of a SPEC plan of the session's
     * repository, that plan's feature becomes the handoff's directory; a later planning handoff
     * that names the same spec replaces it. Any other handoff changes nothing, and neither does an
     * agent's handoff for a SPEC plan of another user.
     *
     * @param session     the session that wrote the handoff
     * @param handoffPath the path below handoffs/, starting with the feature directory
     * @param content     the handoff's markdown
     */
    void linkFeature(Session session, String handoffPath, String content);

    /**
     * Closes the {@link com.korur.oba.apps.skills.plan.enums.PlanKind#SPEC} and
     * {@link com.korur.oba.apps.skills.plan.enums.PlanKind#SESSION} plans still
     * {@link com.korur.oba.apps.skills.plan.enums.PlanReviewState#OPEN} whose latest version came from the given session,
     * once that session has ended: no session waits for their verdict any more, so they leave the plans that wait for
     * review. A plan decided at the same moment keeps its decision.
     * {@link com.korur.oba.apps.skills.plan.enums.PlanKind#AGENT} plans are never closed, since their run ends before an
     * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#ADMIN} or
     * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#OWNER} decides them.
     *
     * @param session the ended session of the batch, locked by the session ingest
     */
    void closeUndecidedPlans(Session session);
}
