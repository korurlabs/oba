package com.korur.oba.apps.skills.lesson.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.lesson.dto.request.LessonDecisionRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonDeliveryRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonEvidenceRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonRequest;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDeliveryCreatedResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDetailResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonEvidenceCreatedResponse;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;

/**
 * The writes of lessons. Every member creates; the author, an ADMIN or an OWNER edits and deletes.
 * A delete is final. Only an {@link com.korur.oba.apps.skills.lesson.enums.LessonStatus#APPROVED}
 * lesson reaches sessions: a lesson from a checkout, or one a MEMBER writes or edits, waits for the
 * decision of an ADMIN or OWNER who neither wrote it nor owns the agent that did. A method that
 * takes a user relies on its caller to have established that the user acts in the organization; a
 * method that takes a machine token checks it itself.
 */
public interface LessonService {

    /**
     * Creates a lesson written by a member, which no session recorded. It is APPROVED when the author
     * is an ADMIN or OWNER, who decides on the lessons of others anyway, and PROPOSED otherwise.
     *
     * @param user           the author
     * @param organizationId the organization of the request
     * @param request        the title, text and optional repository
     * @return the lesson
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 for an agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such repository
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_VAL_002 for
     *         an archived repository
     */
    LessonDetailResponse create(User user, UUID organizationId, LessonRequest request);

    /**
     * Charges one lesson a member adds in the web app to the member's budget, which the lessons
     * their machine tokens add share. It runs before the transaction of
     * {@link #create(User, UUID, LessonRequest)}, so a refused lesson takes no connection of the pool.
     *
     * @param user the signed-in member
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException SKL_SEC_004 when
     *         the member added more than
     *         {@link com.korur.oba.apps.skills.lesson.constant.LessonConstant#USER_LESSONS_PER_MINUTE}
     *         lessons in the minute
     */
    void admitCreate(User user);

    /**
     * Replaces the title, text and repository of a lesson. A lesson of a repository archived since
     * can still be edited; only moving a lesson to an archived repository is refused. An edit by an
     * ADMIN or OWNER keeps the status; an edit by anyone else, the author, puts the lesson back to
     * PROPOSED, so changed text reaches sessions only after a decision.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param lessonId       the lesson
     * @param request        the new title, text and repository
     * @return the lesson
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such lesson or repository
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 for a
     *         member who is neither the author nor ADMIN or OWNER
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_VAL_002 when
     *         the lesson moves to an archived repository
     */
    LessonDetailResponse update(User user, UUID organizationId, UUID lessonId, LessonRequest request);

    /**
     * Deletes a lesson for good.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param lessonId       the lesson
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such lesson
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 for a
     *         member who is neither the author nor ADMIN or OWNER
     */
    void delete(User user, UUID organizationId, UUID lessonId);

    /**
     * Decides on a lesson by the rules of {@link com.korur.oba.apps.skills.lesson.enums.LessonDecision}
     * and records who decided, when and why. The lesson's updatedAt changes with it, so the ETag of
     * the delivery changes when a lesson starts or stops reaching sessions.
     *
     * @param user           the reviewer, an ADMIN or OWNER
     * @param organizationId the organization of the request
     * @param lessonId       the lesson
     * @param request        the decision and its reason
     * @return the lesson after the decision
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 for an agent,
     *         GEN_SEC_003 below ADMIN, SKL_LSN_002 for the author of the lesson or the owner of the
     *         agent that wrote it
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such lesson
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_LSN_001 when the
     *         decision does not apply to the lesson's status
     */
    LessonDetailResponse decide(User user, UUID organizationId, UUID lessonId, LessonDecisionRequest request);

    /**
     * Adds a lesson from a checkout, written by the user of the machine token, which may be an agent's.
     * The lesson is always PROPOSED, and the event that led to it, when the request names one, is
     * kept as its PROPOSAL evidence.
     *
     * @param principal the machine token
     * @param request   the lesson, the checkout's remote and the optional evidence
     * @return the id of the lesson and its page in the web app
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_VAL_018 for an
     *         evidence url a reviewer cannot trust
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when a
     *         lesson of the repository names a remote the organization does not have
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_VAL_002 for
     *         an archived repository
     */
    LessonDeliveryCreatedResponse create(MachinePrincipal principal, LessonDeliveryRequest request);

    /**
     * Charges one lesson a machine adds to the budget of its token and then to the budget of its
     * user, which the lessons the user adds in the web app share, so more tokens give a person no
     * more lessons. It runs before the transaction of
     * {@link #create(MachinePrincipal, LessonDeliveryRequest)}, so a refused lesson takes no
     * connection of the pool.
     *
     * @param principal the machine token
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException SKL_SEC_004
     *         when the token added more lessons in a minute than
     *         {@link com.korur.oba.apps.skills.lesson.constant.LessonConstant#DELIVERY_PROPOSALS_PER_MINUTE},
     *         or its user more than
     *         {@link com.korur.oba.apps.skills.lesson.constant.LessonConstant#USER_LESSONS_PER_MINUTE}, from
     *         every token and the web app together
     */
    void admitCreate(MachinePrincipal principal);

    /**
     * Deletes a lesson for good, under the same rule as a member's delete, for the user of the token.
     *
     * @param principal the machine token
     * @param lessonId  the lesson
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 when the
     *         user of the token is neither the author nor ADMIN or OWNER
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such lesson
     */
    void delete(MachinePrincipal principal, UUID lessonId);

    /**
     * Records a later event an approved lesson would have prevented, as RECURRENCE evidence of the
     * user of the machine token, which may be an agent's. It counts towards the lesson's recurrences
     * since its last decision. The caller charges it like a lesson first, with
     * {@link #admitCreate(MachinePrincipal)}.
     *
     * @param principal the machine token
     * @param lessonId  the lesson
     * @param request   the event
     * @return the id of the evidence
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such APPROVED lesson
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_VAL_018 for a
     *         url a reviewer cannot trust
     */
    LessonEvidenceCreatedResponse addEvidence(MachinePrincipal principal, UUID lessonId, LessonEvidenceRequest request);
}
