package com.korur.oba.apps.kaya.session.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.session.constant.SessionConstant;
import com.korur.oba.apps.kaya.session.dto.projection.SessionCountProjection;
import com.korur.oba.apps.kaya.session.dto.projection.SessionSubscriptionProjection;
import com.korur.oba.apps.kaya.session.dto.response.SessionCountSummaryResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionDetailResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionFiltersResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionHandoffSummaryResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionLinkResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionListResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionSkillUseResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionSubagentResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionUpdatedStreamResponse;
import com.korur.oba.apps.kaya.session.dto.response.embedded.SessionFilterMachineResponse;
import com.korur.oba.apps.kaya.session.dto.response.embedded.SessionFilterSubscriptionResponse;
import com.korur.oba.apps.kaya.session.dto.response.embedded.SessionFilterUserResponse;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.apps.kaya.session.entity.SessionEvent;
import com.korur.oba.apps.kaya.session.entity.SessionHandoffSnapshot;
import com.korur.oba.apps.kaya.session.entity.SessionLink;
import com.korur.oba.apps.kaya.session.entity.SessionSkillUse;
import com.korur.oba.apps.kaya.session.entity.SessionSubagent;
import com.korur.oba.apps.kaya.session.helper.HandoffStatusParser;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Maps sessions and their child rows to responses, field by field. The names and kinds of the
 * repository, user and machine, the account and whether the session waits come from other domains
 * and other tables; the caller resolves them for a whole page at once and passes them in, so a page
 * costs the same queries however many sessions it shows.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class SessionMapper {

    /**
     * Maps a session to its tile on the session wall.
     *
     * @param session                         the session
     * @param repositoryName                  the name of its repository; null when it has none or it is gone
     * @param userDisplayName                 the name of its user; null for a user who left
     * @param machineName                     the name of its machine; null when the machine is gone
     * @param identityConflictUserDisplayName the name of the user whose identity it conflicts with; null without one
     * @param links                           its pull request and ticket links
     * @param userKind                        whether its user is a person or an agent; null when unknown
     * @param identityConflictUserKind        the kind of the conflicting user; null without a conflict
     * @param accountId                       the account it ran under; null when none matches
     * @param waiting                         whether it waits for its user
     * @return the tile
     */
    public SessionListResponse toListResponse(Session session, String repositoryName, String userDisplayName,
            String machineName, String identityConflictUserDisplayName, List<SessionLink> links, UserKind userKind,
            UserKind identityConflictUserKind, UUID accountId, boolean waiting) {
        // The pull requests and tickets linked to the session
        List<SessionLinkResponse> linkResponses = buildLinkResponses(links);

        // The features are copied out of the session row, so the response no longer refers to the entity
        List<String> features = new ArrayList<>(session.getFeatures());

        return SessionListResponse.builder()
                .id(session.getId())
                .sessionId(session.getSessionId())
                .title(session.getTitle())
                .repositoryId(session.getRepositoryId())
                .repositoryName(repositoryName)
                .userId(session.getUserId())
                .userDisplayName(userDisplayName)
                .userKind(userKind)
                .machineId(session.getMachineId())
                .machineName(machineName)
                .identityConflictUserId(session.getIdentityConflictUserId())
                .identityConflictUserDisplayName(identityConflictUserDisplayName)
                .identityConflictUserKind(identityConflictUserKind)
                .branch(session.getBranch())
                .model(session.getModel())
                .claudeCodeVersion(session.getClaudeCodeVersion())
                .accountEmail(session.getAccountEmail())
                .accountOrganizationUuid(session.getAccountOrganizationUuid())
                .accountId(accountId)
                .accountOrganizationName(session.getAccountOrganizationName())
                .billingType(session.getBillingType())
                .seatTier(session.getSeatTier())
                .startedAt(session.getStartedAt())
                .lastEventAt(session.getLastEventAt())
                .ended(session.isEnded())
                .waiting(waiting)
                .eventCount(session.getEventCount())
                .features(features)
                .links(linkResponses)
                .createdAt(session.getCreatedAt())
                .build();
    }

    /**
     * Maps a session to its detail page, with its subagents, skills and handoff files.
     *
     * @param session                         the session
     * @param repositoryName                  the name of its repository; null when it has none or it is gone
     * @param userDisplayName                 the name of its user; null for a user who left
     * @param machineName                     the name of its machine; null when the machine is gone
     * @param identityConflictUserDisplayName the name of the user whose identity it conflicts with; null without one
     * @param links                           its pull request and ticket links
     * @param subagents                       the subagents it started
     * @param skillUses                       the skills it used
     * @param handoffs                        the newest snapshot of each handoff file it wrote
     * @param releaseNumber                   the number of the release it shipped in; null when not released
     * @param userKind                        whether its user is a person or an agent; null when unknown
     * @param identityConflictUserKind        the kind of the conflicting user; null without a conflict
     * @param accountId                       the account it ran under; null when none matches
     * @return the detail
     */
    public SessionDetailResponse toDetailResponse(Session session, String repositoryName, String userDisplayName,
            String machineName, String identityConflictUserDisplayName, List<SessionLink> links,
            List<SessionSubagent> subagents, List<SessionSkillUse> skillUses, List<SessionHandoffSnapshot> handoffs,
            Integer releaseNumber, UserKind userKind, UserKind identityConflictUserKind, UUID accountId) {
        // The pull requests and tickets linked to the session
        List<SessionLinkResponse> linkResponses = buildLinkResponses(links);

        // The subagents and skills the session used, in the order the caller read them
        List<SessionSubagentResponse> subagentResponses = buildSubagentResponses(subagents);
        List<SessionSkillUseResponse> skillUseResponses = buildSkillUseResponses(skillUses);

        // Each handoff file with the status its text declares, without the text itself
        List<SessionHandoffSummaryResponse> handoffSummaries = buildHandoffSummaries(handoffs);

        // The features are copied out of the session row, so the response no longer refers to the entity
        List<String> features = new ArrayList<>(session.getFeatures());

        return SessionDetailResponse.builder()
                .id(session.getId())
                .sessionId(session.getSessionId())
                .title(session.getTitle())
                .repositoryId(session.getRepositoryId())
                .repositoryName(repositoryName)
                .userId(session.getUserId())
                .userDisplayName(userDisplayName)
                .userKind(userKind)
                .machineId(session.getMachineId())
                .machineName(machineName)
                .identityConflictUserId(session.getIdentityConflictUserId())
                .identityConflictUserDisplayName(identityConflictUserDisplayName)
                .identityConflictUserKind(identityConflictUserKind)
                .branch(session.getBranch())
                .model(session.getModel())
                .claudeCodeVersion(session.getClaudeCodeVersion())
                .accountEmail(session.getAccountEmail())
                .accountOrganizationUuid(session.getAccountOrganizationUuid())
                .accountId(accountId)
                .accountOrganizationName(session.getAccountOrganizationName())
                .billingType(session.getBillingType())
                .seatTier(session.getSeatTier())
                .startedAt(session.getStartedAt())
                .lastEventAt(session.getLastEventAt())
                .ended(session.isEnded())
                .eventCount(session.getEventCount())
                .features(features)
                .links(linkResponses)
                .sessionTitle(session.getSessionTitle())
                .firstPrompt(session.getFirstPrompt())
                .cwd(session.getCwd())
                .gitAuthorEmail(session.getGitAuthorEmail())
                .subagents(subagentResponses)
                .skillUses(skillUseResponses)
                .handoffs(handoffSummaries)
                .releaseId(session.getReleaseId())
                .releaseNumber(releaseNumber)
                .releaseState(session.getReleaseState())
                .deliveredBy(session.getDeliveredBy())
                .createdAt(session.getCreatedAt())
                .updatedAt(session.getUpdatedAt())
                .build();
    }

    /**
     * Maps one pull request or ticket link of a session.
     *
     * @param link the link
     * @return the link response
     */
    public SessionLinkResponse toLinkResponse(SessionLink link) {
        return SessionLinkResponse.builder()
                .id(link.getId())
                .kind(link.getKind())
                .reference(link.getReference())
                .url(link.getUrl())
                .source(link.getSource())
                .createdBy(link.getCreatedBy())
                .createdAt(link.getCreatedAt())
                .build();
    }

    /**
     * Maps handoff snapshots to handoff files with their text, in the given order.
     *
     * @param snapshots the snapshots
     * @return one handoff per snapshot
     */
    public List<SessionHandoffResponse> toHandoffResponses(List<SessionHandoffSnapshot> snapshots) {
        // Each handoff file with its text and the status that text declares
        return buildHandoffResponses(snapshots);
    }

    /**
     * Maps the session count of one user or machine.
     *
     * @param projection the counted row
     * @return the count summary
     */
    public SessionCountSummaryResponse toCountSummaryResponse(SessionCountProjection projection) {
        return SessionCountSummaryResponse.builder()
                .id(projection.getId())
                .sessions(projection.getSessions())
                .lastEventAt(projection.getLastEventAt())
                .build();
    }

    /**
     * Maps a user the session filter offers.
     *
     * @param id          the user
     * @param displayName the user's name
     * @return the filter entry
     */
    public SessionFilterUserResponse toFilterUserResponse(UUID id, String displayName) {
        return SessionFilterUserResponse.builder()
                .id(id)
                .displayName(displayName)
                .build();
    }

    /**
     * Maps a machine the session filter offers.
     *
     * @param id          the machine
     * @param machineName the machine's name
     * @param userId      the user the machine belongs to
     * @return the filter entry
     */
    public SessionFilterMachineResponse toFilterMachineResponse(UUID id, String machineName, UUID userId) {
        return SessionFilterMachineResponse.builder()
                .id(id)
                .machineName(machineName)
                .userId(userId)
                .build();
    }

    /**
     * Maps the subscriptions the session filter offers, in the given order.
     *
     * @param projections the subscriptions sessions ran under
     * @return one filter entry per subscription
     */
    public List<SessionFilterSubscriptionResponse> toFilterSubscriptionResponses(
            List<SessionSubscriptionProjection> projections) {
        // One filter entry per subscription
        return buildFilterSubscriptions(projections);
    }

    /**
     * Puts together the options of the session filter.
     *
     * @param users         the users to filter by
     * @param machines      the machines to filter by
     * @param models        the models to filter by
     * @param subscriptions the subscriptions to filter by
     * @return the filter options
     */
    public SessionFiltersResponse toFiltersResponse(List<SessionFilterUserResponse> users,
            List<SessionFilterMachineResponse> machines, List<String> models,
            List<SessionFilterSubscriptionResponse> subscriptions) {
        return SessionFiltersResponse.builder()
                .users(users)
                .machines(machines)
                .models(models)
                .subscriptions(subscriptions)
                .build();
    }

    /**
     * Maps the notice that a session received new events.
     *
     * @param sessionId   the Claude Code session id
     * @param lastEventAt when its newest event happened
     * @return the notice
     */
    public SessionUpdatedStreamResponse toUpdatedStreamResponse(String sessionId, Instant lastEventAt) {
        return SessionUpdatedStreamResponse.builder()
                .sessionId(sessionId)
                .lastEventAt(lastEventAt)
                .build();
    }

    /**
     * Maps events as the recorder wrote them, in the given order: each payload with seq, at, event and
     * agent_id put back, the shape the session view replays.
     *
     * @param events the events
     * @return one map per event
     */
    public List<Map<String, Object>> toEventResponses(List<SessionEvent> events) {
        // Each event as the recorder sent it
        return buildEventResponses(events);
    }

    private List<SessionLinkResponse> buildLinkResponses(List<SessionLink> links) {
        List<SessionLinkResponse> linkResponses = new ArrayList<>();
        for (SessionLink link : links) {
            linkResponses.add(toLinkResponse(link));
        }
        return linkResponses;
    }

    private List<SessionSubagentResponse> buildSubagentResponses(List<SessionSubagent> subagents) {
        List<SessionSubagentResponse> subagentResponses = new ArrayList<>();
        for (SessionSubagent subagent : subagents) {
            subagentResponses.add(SessionSubagentResponse.builder()
                    .agentId(subagent.getAgentId())
                    .subagentType(subagent.getSubagentType())
                    .model(subagent.getModel())
                    .description(subagent.getDescription())
                    .startedAt(subagent.getStartedAt())
                    .endedAt(subagent.getEndedAt())
                    .build());
        }
        return subagentResponses;
    }

    private List<SessionSkillUseResponse> buildSkillUseResponses(List<SessionSkillUse> skillUses) {
        List<SessionSkillUseResponse> skillUseResponses = new ArrayList<>();
        for (SessionSkillUse skillUse : skillUses) {
            skillUseResponses.add(SessionSkillUseResponse.builder()
                    .skill(skillUse.getSkill())
                    .source(skillUse.getSource())
                    .useCount(skillUse.getUseCount())
                    .firstUsedAt(skillUse.getFirstUsedAt())
                    .build());
        }
        return skillUseResponses;
    }

    /** The status of a handoff file is the one its text declares, read by {@link HandoffStatusParser}. */
    private List<SessionHandoffSummaryResponse> buildHandoffSummaries(List<SessionHandoffSnapshot> snapshots) {
        List<SessionHandoffSummaryResponse> summaries = new ArrayList<>();
        for (SessionHandoffSnapshot snapshot : snapshots) {
            summaries.add(SessionHandoffSummaryResponse.builder()
                    .path(snapshot.getPath())
                    .status(HandoffStatusParser.statusOf(snapshot.getContent()))
                    .capturedAt(snapshot.getCapturedAt())
                    .build());
        }
        return summaries;
    }

    /** The status of a handoff file is the one its text declares, read by {@link HandoffStatusParser}. */
    private List<SessionHandoffResponse> buildHandoffResponses(List<SessionHandoffSnapshot> snapshots) {
        List<SessionHandoffResponse> handoffs = new ArrayList<>();
        for (SessionHandoffSnapshot snapshot : snapshots) {
            handoffs.add(SessionHandoffResponse.builder()
                    .path(snapshot.getPath())
                    .status(HandoffStatusParser.statusOf(snapshot.getContent()))
                    .content(snapshot.getContent())
                    .capturedAt(snapshot.getCapturedAt())
                    .build());
        }
        return handoffs;
    }

    private List<SessionFilterSubscriptionResponse> buildFilterSubscriptions(
            List<SessionSubscriptionProjection> projections) {
        List<SessionFilterSubscriptionResponse> subscriptions = new ArrayList<>();
        for (SessionSubscriptionProjection projection : projections) {
            subscriptions.add(SessionFilterSubscriptionResponse.builder()
                    .uuid(projection.getUuid())
                    .name(projection.getName())
                    .billingType(projection.getBillingType())
                    .seatTier(projection.getSeatTier())
                    .build());
        }
        return subscriptions;
    }

    /**
     * The recorder keeps seq, at, event and agent_id in their own columns; they go back into the
     * payload. A main-session event has no agent id, so the key stays out.
     */
    private List<Map<String, Object>> buildEventResponses(List<SessionEvent> events) {
        List<Map<String, Object>> eventResponses = new ArrayList<>();
        for (SessionEvent event : events) {
            Map<String, Object> eventResponse = new HashMap<>(event.getPayload());
            eventResponse.put(SessionConstant.EVENT_SEQ, event.getSeq());
            eventResponse.put(SessionConstant.EVENT_AT, event.getAt().toString());
            eventResponse.put(SessionConstant.EVENT_NAME, event.getEvent());
            if (event.getAgentId() != null) {
                eventResponse.put(SessionConstant.EVENT_AGENT_ID, event.getAgentId());
            }
            eventResponses.add(eventResponse);
        }
        return eventResponses;
    }
}
