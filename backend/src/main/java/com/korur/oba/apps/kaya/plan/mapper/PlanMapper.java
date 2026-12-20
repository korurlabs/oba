package com.korur.oba.apps.kaya.plan.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.kaya.plan.dto.request.AgentPlanReviewDecisionRequest;
import com.korur.oba.apps.kaya.plan.dto.request.PlanFeedbackRequest;
import com.korur.oba.apps.kaya.plan.dto.response.AgentPlanReviewDecisionResponse;
import com.korur.oba.apps.kaya.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanDetailResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackAckResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackDeliveryResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFiltersResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionContentResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionDiffResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.AgentPlanReviewTicketResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanHandoffResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanSessionResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanVersionSummaryResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanFeedback;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.AgentPlanReviewDecision;
import com.korur.oba.apps.kaya.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.agent.dto.AgentTicketView;

/**
 * Maps plans, their versions and their feedback to responses. The plan keeps plain ids of other
 * domains, so the names of its repository, pack, user and reviewers and the Claude Code ids
 * of its sessions are resolved by the caller, for a whole page at once, and passed in.
 */
@Mapper(componentModel = "spring")
public interface PlanMapper {

    PlanReferenceResponse toReferenceResponse(UUID id, String name);

    /**
     * Maps a plan to its row in the plans list, with the names of its repository, pack and user and, for an agent
     * plan, the key and board of its ticket, which the caller reads for the whole page at once.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plan       the plan
     * @param repository the plan's repository with its name
     * @param pack       the pack a spec is about with its name; null when it is about none
     * @param user       the user of the latest version with their name
     * @param ticket     the ticket of an agent plan, also a deleted one; null for the other kinds and when the
     *                   ticket row was removed
     * @return the row
     */
    @Mapping(target = "id", source = "plan.id")
    @Mapping(target = "repository", source = "repository")
    @Mapping(target = "pack", source = "pack")
    @Mapping(target = "user", source = "user")
    @Mapping(target = "title", source = "plan.title")
    @Mapping(target = "ticketKey", source = "ticket.key")
    @Mapping(target = "ticketBoardId", source = "ticket.boardId")
    PlanListResponse toListResponse(Plan plan, PlanReferenceResponse repository, PlanReferenceResponse pack,
            PlanReferenceResponse user, AgentTicketView ticket);

    @Mapping(target = "id", source = "plan.id")
    @Mapping(target = "repository", source = "repository")
    @Mapping(target = "pack", source = "pack")
    @Mapping(target = "user", source = "user")
    @Mapping(target = "title", source = "plan.title")
    @Mapping(target = "latestSession", source = "latestSession")
    @Mapping(target = "versions", source = "versions")
    @Mapping(target = "feedback", source = "feedback")
    @Mapping(target = "handoffs", source = "handoffs")
    @Mapping(target = "planningHandoffPath", source = "planningHandoffPath")
    @Mapping(target = "canApprove", source = "canApprove")
    @Mapping(target = "ticketKey", source = "ticket.key")
    @Mapping(target = "ticketBoardId", source = "ticket.boardId")
    @Mapping(target = "chatInputs", source = "chatInputs")
    PlanDetailResponse toDetailResponse(Plan plan, PlanReferenceResponse repository, PlanReferenceResponse pack,
            PlanReferenceResponse user, PlanSessionResponse latestSession, List<PlanVersionSummaryResponse> versions,
            List<PlanFeedbackResponse> feedback, List<PlanHandoffResponse> handoffs, String planningHandoffPath,
            boolean canApprove, AgentTicketView ticket, List<AgentChatInputRef> chatInputs);

    PlanSessionResponse toSessionResponse(Session session);

    @Mapping(target = "number", source = "version.number")
    @Mapping(target = "source", source = "version.source")
    @Mapping(target = "sessionId", source = "sessionId")
    @Mapping(target = "capturedAt", source = "version.capturedAt")
    @Mapping(target = "lineCount", source = "version.lineCount")
    PlanVersionSummaryResponse toVersionSummaryResponse(PlanVersion version, String sessionId);

    PlanVersionContentResponse toVersionContentResponse(PlanVersion version);

    PlanVersionDiffResponse toVersionDiffResponse(int number, String diff);

    @Mapping(target = "id", source = "feedback.id")
    @Mapping(target = "versionNumber", source = "versionNumber")
    @Mapping(target = "reviewer", source = "reviewer")
    @Mapping(target = "createdAt", source = "feedback.createdAt")
    PlanFeedbackResponse toFeedbackResponse(PlanFeedback feedback, int versionNumber, PlanReferenceResponse reviewer);

    /**
     * The feedback for a reader who may not read the plan user's sessions: everything the reviewer wrote and when
     * it was delivered, without the session that received it.
     */
    @Mapping(target = "deliveredSessionId", ignore = true)
    PlanFeedbackResponse toFeedbackResponseWithoutDelivery(PlanFeedbackResponse feedback);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deliveredAt", ignore = true)
    @Mapping(target = "deliveredSessionId", ignore = true)
    @Mapping(target = "planId", source = "planId")
    @Mapping(target = "versionId", source = "versionId")
    @Mapping(target = "reviewerId", source = "reviewerId")
    @Mapping(target = "decision", source = "request.decision")
    @Mapping(target = "comment", source = "request.comment")
    @Mapping(target = "lineStart", source = "request.lineStart")
    @Mapping(target = "lineEnd", source = "request.lineEnd")
    @Mapping(target = "quote", source = "request.quote")
    PlanFeedback toFeedbackEntity(UUID planId, UUID versionId, UUID reviewerId, PlanFeedbackRequest request);

    @Mapping(target = "path", source = "handoff.path")
    @Mapping(target = "status", source = "handoff.status")
    @Mapping(target = "unitNumber", source = "unitNumber")
    @Mapping(target = "content", source = "handoff.content")
    PlanHandoffResponse toHandoffResponse(SessionHandoffResponse handoff, Integer unitNumber);

    PlanFiltersResponse toFiltersResponse(List<PlanReferenceResponse> repositories, List<PlanReferenceResponse> packs,
            List<PlanReferenceResponse> users);

    /**
     * The feedback as the CLI injects it into a session. The plan gives the kind, path and latest
     * version; the feedback gives everything the reviewer wrote.
     */
    @Mapping(target = "id", source = "feedback.id")
    @Mapping(target = "planId", source = "plan.id")
    @Mapping(target = "planUrl", source = "planUrl")
    @Mapping(target = "kind", source = "plan.kind")
    @Mapping(target = "path", source = "plan.path")
    @Mapping(target = "versionNumber", source = "versionNumber")
    @Mapping(target = "latestVersionNumber", source = "plan.latestVersionNumber")
    @Mapping(target = "sessionId", source = "sessionId")
    @Mapping(target = "reviewerName", source = "reviewerName")
    @Mapping(target = "decision", source = "feedback.decision")
    @Mapping(target = "comment", source = "feedback.comment")
    @Mapping(target = "lineStart", source = "feedback.lineStart")
    @Mapping(target = "lineEnd", source = "feedback.lineEnd")
    @Mapping(target = "quote", source = "feedback.quote")
    @Mapping(target = "createdAt", source = "feedback.createdAt")
    PlanFeedbackDeliveryResponse toDeliveryResponse(PlanFeedback feedback, Plan plan, String planUrl, int versionNumber,
            String sessionId, String reviewerName);

    PlanFeedbackAckResponse toAckResponse(String sessionId, int acknowledged);

    /** A plan a session wrote, as the session's CLI shows it while the session waits for the verdict. */
    @Mapping(target = "planId", source = "plan.id")
    @Mapping(target = "kind", source = "plan.kind")
    @Mapping(target = "planUrl", source = "planUrl")
    @Mapping(target = "latestVersionNumber", source = "plan.latestVersionNumber")
    @Mapping(target = "reviewState", source = "plan.reviewState")
    PlanVerdictResponse toVerdictResponse(Plan plan, String planUrl);

    /**
     * The approval the plan's own user gave in the terminal of the session that wrote the plan. It counts
     * as delivered to that session at once: the session gave it, so the CLI never hands it back.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "comment", ignore = true)
    @Mapping(target = "lineStart", ignore = true)
    @Mapping(target = "lineEnd", ignore = true)
    @Mapping(target = "quote", ignore = true)
    @Mapping(target = "decision", constant = "APPROVE")
    @Mapping(target = "planId", source = "planId")
    @Mapping(target = "versionId", source = "versionId")
    @Mapping(target = "reviewerId", source = "reviewerId")
    @Mapping(target = "deliveredAt", source = "deliveredAt")
    @Mapping(target = "deliveredSessionId", source = "deliveredSessionId")
    PlanFeedback toSessionApprovalEntity(UUID planId, UUID versionId, UUID reviewerId, Instant deliveredAt,
            String deliveredSessionId);

    /**
     * A version of an {@link com.korur.oba.apps.kaya.plan.enums.PlanKind#AGENT} plan as the reviewer agent reads it,
     * with the ticket it was written for and the repository it changes, which the caller resolves.
     */
    @Mapping(target = "planId", source = "plan.id")
    @Mapping(target = "versionId", source = "version.id")
    @Mapping(target = "latest", source = "latest")
    @Mapping(target = "reviewState", source = "plan.reviewState")
    @Mapping(target = "ticket", source = "ticket")
    @Mapping(target = "repository", source = "repository")
    @Mapping(target = "content", source = "version.content")
    AgentPlanReviewResponse toAgentPlanReviewResponse(Plan plan, PlanVersion version, boolean latest,
            AgentTicketView ticket, String repository);

    AgentPlanReviewTicketResponse toAgentPlanReviewTicketResponse(AgentTicketView ticket);

    /**
     * The reviewer agent's verdict as the feedback a person gives on a version, so the plan's own checks and
     * storage apply to it unchanged. Each {@link AgentPlanReviewDecision} has the
     * {@link com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision} of the same name. A blank comment becomes
     * none, so an approval without words is stored like a person's and a request for changes without words is
     * refused like a person's. The verdict speaks about the whole version, so it names no lines and quotes nothing.
     */
    @Mapping(target = "versionNumber", source = "versionNumber")
    @Mapping(target = "decision", source = "request.decision")
    @Mapping(target = "comment", source = "request.comment", qualifiedByName = "blankToNull")
    @Mapping(target = "lineStart", ignore = true)
    @Mapping(target = "lineEnd", ignore = true)
    @Mapping(target = "quote", ignore = true)
    PlanFeedbackRequest toFeedbackRequest(AgentPlanReviewDecisionRequest request, int versionNumber);

    /** The reviewer agent's verdict as stored: the feedback on the version, with the verdict the agent gave. */
    @Mapping(target = "planId", source = "feedback.planId")
    @Mapping(target = "versionId", source = "feedback.versionId")
    @Mapping(target = "decision", source = "decision")
    @Mapping(target = "feedbackId", source = "feedback.id")
    AgentPlanReviewDecisionResponse toAgentPlanReviewDecisionResponse(PlanFeedback feedback,
            AgentPlanReviewDecision decision);

    /**
     * A comment as the plan stores it: stripped, and none when it is missing or blank, so feedback has one empty
     * state whatever the caller sent.
     *
     * @param comment the comment as sent, may be null
     * @return the stripped comment, or null when it is missing or blank
     */
    @Named("blankToNull")
    default String blankToNull(String comment) {
        return TextUtil.blankToNull(comment);
    }
}
