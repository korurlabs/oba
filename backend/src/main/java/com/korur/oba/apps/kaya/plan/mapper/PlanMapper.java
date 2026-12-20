package com.korur.oba.apps.kaya.plan.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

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
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Maps plans, their versions and their feedback to responses. The plan keeps plain ids of other
 * domains, so the names of its repository, pack, user and reviewers and the Claude Code ids
 * of its sessions are resolved by the caller, for a whole page at once, and passed in.
 *
 * Each field is set by name, so a reader sees every value a client receives.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class PlanMapper {

    public PlanReferenceResponse toReferenceResponse(UUID id, String name) {
        // A repository or a pack has no kind; only a user reference says whether it names a person or an agent
        return PlanReferenceResponse.builder()
                .id(id)
                .name(name)
                .userKind(null)
                .build();
    }

    /**
     * A reference to a user or reviewer of a plan, with its {@link UserKind}, so the plan pages can mark agents.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id       the user
     * @param name     the display name; null when no longer known
     * @param userKind whether the user is a person or an agent; null when no longer known
     * @return the reference
     */
    public PlanReferenceResponse toUserReferenceResponse(UUID id, String name, UserKind userKind) {
        return PlanReferenceResponse.builder()
                .id(id)
                .name(name)
                .userKind(userKind)
                .build();
    }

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
    public PlanListResponse toListResponse(Plan plan, PlanReferenceResponse repository, PlanReferenceResponse pack,
            PlanReferenceResponse user, AgentTicketView ticket) {
        // The key and board of an agent plan's ticket; other plans, and a ticket row removed since, name none
        String ticketKey = selectTicketKey(ticket);
        UUID ticketBoardId = selectTicketBoard(ticket);

        return PlanListResponse.builder()
                .id(plan.getId())
                .kind(plan.getKind())
                .title(plan.getTitle())
                .path(plan.getPath())
                .ticketId(plan.getTicketId())
                .ticketKey(ticketKey)
                .ticketBoardId(ticketBoardId)
                .repository(repository)
                .pack(pack)
                .user(user)
                .reviewState(plan.getReviewState())
                .latestVersionNumber(plan.getLatestVersionNumber())
                .openFeedbackCount(plan.getOpenFeedbackCount())
                .lastChangedAt(plan.getLastChangedAt())
                .build();
    }

    public PlanDetailResponse toDetailResponse(Plan plan, PlanReferenceResponse repository, PlanReferenceResponse pack,
            PlanReferenceResponse user, PlanSessionResponse latestSession, List<PlanVersionSummaryResponse> versions,
            List<PlanFeedbackResponse> feedback, List<PlanHandoffResponse> handoffs, String planningHandoffPath,
            boolean canApprove, AgentTicketView ticket, List<AgentChatInputRef> chatInputs) {
        // The key and board of an agent plan's ticket; other plans, and a ticket row removed since, name none
        String ticketKey = selectTicketKey(ticket);
        UUID ticketBoardId = selectTicketBoard(ticket);

        return PlanDetailResponse.builder()
                .id(plan.getId())
                .kind(plan.getKind())
                .title(plan.getTitle())
                .path(plan.getPath())
                .ticketId(plan.getTicketId())
                .ticketKey(ticketKey)
                .ticketBoardId(ticketBoardId)
                .repository(repository)
                .pack(pack)
                .user(user)
                .reviewState(plan.getReviewState())
                .latestVersionNumber(plan.getLatestVersionNumber())
                .openFeedbackCount(plan.getOpenFeedbackCount())
                .lastChangedAt(plan.getLastChangedAt())
                .feature(plan.getFeature())
                .latestSession(latestSession)
                .versions(versions)
                .feedback(feedback)
                .handoffs(handoffs)
                .planningHandoffPath(planningHandoffPath)
                .canApprove(canApprove)
                .chatInputs(chatInputs)
                .build();
    }

    public PlanSessionResponse toSessionResponse(Session session) {
        return PlanSessionResponse.builder()
                .sessionId(session.getSessionId())
                .title(session.getTitle())
                .ended(session.isEnded())
                .branch(session.getBranch())
                .build();
    }

    public PlanVersionSummaryResponse toVersionSummaryResponse(PlanVersion version, String sessionId) {
        return PlanVersionSummaryResponse.builder()
                .number(version.getNumber())
                .source(version.getSource())
                .sessionId(sessionId)
                .capturedAt(version.getCapturedAt())
                .lineCount(version.getLineCount())
                .build();
    }

    public PlanVersionContentResponse toVersionContentResponse(PlanVersion version) {
        return PlanVersionContentResponse.builder()
                .number(version.getNumber())
                .content(version.getContent())
                .build();
    }

    public PlanVersionDiffResponse toVersionDiffResponse(int number, String diff) {
        return PlanVersionDiffResponse.builder()
                .number(number)
                .diff(diff)
                .build();
    }

    public PlanFeedbackResponse toFeedbackResponse(PlanFeedback feedback, int versionNumber,
            PlanReferenceResponse reviewer) {
        return PlanFeedbackResponse.builder()
                .id(feedback.getId())
                .versionNumber(versionNumber)
                .reviewer(reviewer)
                .decision(feedback.getDecision())
                .comment(feedback.getComment())
                .lineStart(feedback.getLineStart())
                .lineEnd(feedback.getLineEnd())
                .quote(feedback.getQuote())
                .createdAt(feedback.getCreatedAt())
                .deliveredAt(feedback.getDeliveredAt())
                .deliveredSessionId(feedback.getDeliveredSessionId())
                .build();
    }

    /**
     * The feedback for a reader who may not read the plan user's sessions: everything the reviewer wrote and when
     * it was delivered, without the session that received it.
     */
    public PlanFeedbackResponse toFeedbackResponseWithoutDelivery(PlanFeedbackResponse feedback) {
        // The receiving session stays out: it names a session of the plan's user the reader may not read
        return PlanFeedbackResponse.builder()
                .id(feedback.id())
                .versionNumber(feedback.versionNumber())
                .reviewer(feedback.reviewer())
                .decision(feedback.decision())
                .comment(feedback.comment())
                .lineStart(feedback.lineStart())
                .lineEnd(feedback.lineEnd())
                .quote(feedback.quote())
                .createdAt(feedback.createdAt())
                .deliveredAt(feedback.deliveredAt())
                .deliveredSessionId(null)
                .build();
    }

    public PlanFeedback toFeedbackEntity(UUID planId, UUID versionId, UUID reviewerId, PlanFeedbackRequest request) {
        return PlanFeedback.builder()
                .planId(planId)
                .versionId(versionId)
                .reviewerId(reviewerId)
                .decision(request.decision())
                .comment(request.comment())
                .lineStart(request.lineStart())
                .lineEnd(request.lineEnd())
                .quote(request.quote())
                .build();
    }

    public PlanHandoffResponse toHandoffResponse(SessionHandoffResponse handoff, Integer unitNumber) {
        return PlanHandoffResponse.builder()
                .path(handoff.path())
                .status(handoff.status())
                .unitNumber(unitNumber)
                .content(handoff.content())
                .build();
    }

    public PlanFiltersResponse toFiltersResponse(List<PlanReferenceResponse> repositories,
            List<PlanReferenceResponse> packs, List<PlanReferenceResponse> users) {
        return PlanFiltersResponse.builder()
                .repositories(repositories)
                .packs(packs)
                .users(users)
                .build();
    }

    /**
     * The feedback as the CLI injects it into a session. The plan gives the kind, path and latest
     * version; the feedback gives everything the reviewer wrote.
     */
    public PlanFeedbackDeliveryResponse toDeliveryResponse(PlanFeedback feedback, Plan plan, String planUrl,
            int versionNumber, String sessionId, String reviewerName) {
        return PlanFeedbackDeliveryResponse.builder()
                .id(feedback.getId())
                .planId(plan.getId())
                .planUrl(planUrl)
                .kind(plan.getKind())
                .path(plan.getPath())
                .versionNumber(versionNumber)
                .latestVersionNumber(plan.getLatestVersionNumber())
                .sessionId(sessionId)
                .reviewerName(reviewerName)
                .decision(feedback.getDecision())
                .comment(feedback.getComment())
                .lineStart(feedback.getLineStart())
                .lineEnd(feedback.getLineEnd())
                .quote(feedback.getQuote())
                .createdAt(feedback.getCreatedAt())
                .build();
    }

    public PlanFeedbackAckResponse toAckResponse(String sessionId, int acknowledged) {
        return PlanFeedbackAckResponse.builder()
                .sessionId(sessionId)
                .acknowledged(acknowledged)
                .build();
    }

    /** A plan a session wrote, as the session's CLI shows it while the session waits for the verdict. */
    public PlanVerdictResponse toVerdictResponse(Plan plan, String planUrl) {
        return PlanVerdictResponse.builder()
                .planId(plan.getId())
                .kind(plan.getKind())
                .planUrl(planUrl)
                .latestVersionNumber(plan.getLatestVersionNumber())
                .reviewState(plan.getReviewState())
                .build();
    }

    /**
     * The approval the plan's own user gave in the terminal of the session that wrote the plan. It counts
     * as delivered to that session at once: the session gave it, so the CLI never hands it back.
     */
    public PlanFeedback toSessionApprovalEntity(UUID planId, UUID versionId, UUID reviewerId, Instant deliveredAt,
            String deliveredSessionId) {
        return PlanFeedback.builder()
                .planId(planId)
                .versionId(versionId)
                .reviewerId(reviewerId)
                .decision(PlanFeedbackDecision.APPROVE)
                .deliveredAt(deliveredAt)
                .deliveredSessionId(deliveredSessionId)
                .build();
    }

    /**
     * A version of an {@link com.korur.oba.apps.kaya.plan.enums.PlanKind#AGENT} plan as the reviewer agent reads it,
     * with the ticket it was written for and the repository it changes, which the caller resolves.
     */
    public AgentPlanReviewResponse toAgentPlanReviewResponse(Plan plan, PlanVersion version, boolean latest,
            AgentTicketView ticket, String repository) {
        // The ticket the plan was written for; a ticket removed since names none
        AgentPlanReviewTicketResponse reviewTicket = buildReviewTicket(ticket);

        return AgentPlanReviewResponse.builder()
                .planId(plan.getId())
                .versionId(version.getId())
                .latest(latest)
                .reviewState(plan.getReviewState())
                .ticket(reviewTicket)
                .repository(repository)
                .content(version.getContent())
                .build();
    }

    public AgentPlanReviewTicketResponse toAgentPlanReviewTicketResponse(AgentTicketView ticket) {
        return AgentPlanReviewTicketResponse.builder()
                .key(ticket.key())
                .title(ticket.title())
                .description(ticket.description())
                .build();
    }

    /**
     * The reviewer agent's verdict as the feedback a person gives on a version, so the plan's own checks and
     * storage apply to it unchanged. Each {@link AgentPlanReviewDecision} has the
     * {@link com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision} of the same name. A blank comment becomes
     * none, so an approval without words is stored like a person's and a request for changes without words is
     * refused like a person's. The verdict speaks about the whole version, so it names no lines and quotes nothing.
     */
    public PlanFeedbackRequest toFeedbackRequest(AgentPlanReviewDecisionRequest request, int versionNumber) {
        // The person's decision of the same name as the agent's verdict
        PlanFeedbackDecision decision = selectFeedbackDecision(request.decision());

        // A comment as the plan stores it: stripped, and none when it is missing or blank
        String comment = TextUtil.blankToNull(request.comment());

        return PlanFeedbackRequest.builder()
                .versionNumber(versionNumber)
                .decision(decision)
                .comment(comment)
                .lineStart(null)
                .lineEnd(null)
                .quote(null)
                .build();
    }

    /** The reviewer agent's verdict as stored: the feedback on the version, with the verdict the agent gave. */
    public AgentPlanReviewDecisionResponse toAgentPlanReviewDecisionResponse(PlanFeedback feedback,
            AgentPlanReviewDecision decision) {
        return AgentPlanReviewDecisionResponse.builder()
                .planId(feedback.getPlanId())
                .versionId(feedback.getVersionId())
                .decision(decision)
                .feedbackId(feedback.getId())
                .build();
    }

    private String selectTicketKey(AgentTicketView ticket) {
        // A plan without a ticket, or with a ticket row removed since, names no key
        if (ticket == null) {
            return null;
        }
        return ticket.key();
    }

    private UUID selectTicketBoard(AgentTicketView ticket) {
        // A plan without a ticket, or with a ticket row removed since, names no board
        if (ticket == null) {
            return null;
        }
        return ticket.boardId();
    }

    private AgentPlanReviewTicketResponse buildReviewTicket(AgentTicketView ticket) {
        // A ticket removed since the plan was written names none
        if (ticket == null) {
            return null;
        }
        return toAgentPlanReviewTicketResponse(ticket);
    }

    private PlanFeedbackDecision selectFeedbackDecision(AgentPlanReviewDecision decision) {
        // A request without a verdict stays without one, so the plan's own checks refuse it
        if (decision == null) {
            return null;
        }
        // Each verdict decides the version the way a person's decision of the same name does
        return switch (decision) {
            case APPROVE -> PlanFeedbackDecision.APPROVE;
            case REQUEST_CHANGES -> PlanFeedbackDecision.REQUEST_CHANGES;
        };
    }
}
