package com.korur.oba.apps.kaya.session.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.session.dto.projection.SessionCountProjection;
import com.korur.oba.apps.kaya.session.dto.projection.SessionSubscriptionProjection;
import com.korur.oba.apps.kaya.session.dto.response.SessionCountSummaryResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionDetailResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionFiltersResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionLinkResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionListResponse;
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
import com.korur.oba.apps.kaya.session.enums.SessionDeliveredBy;
import com.korur.oba.apps.kaya.session.enums.SessionLinkKind;
import com.korur.oba.apps.kaya.session.enums.SessionLinkSource;
import com.korur.oba.apps.kaya.session.enums.SessionReleaseState;
import com.korur.oba.apps.kaya.session.enums.SessionSkillUseSource;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Every field a session response carries is copied from the session or from the values the caller
 * resolved for the page, so a field left out of the mapper fails here.
 */
class SessionMapperUnitTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-01T09:30:00Z");
    private static final String DONE_HANDOFF = "# Handoff\n\n**Status:** DONE\n\n## Scope\n";

    private final SessionMapper sessionMapper = new SessionMapper();

    @Nested
    @DisplayName("Showing a session as a tile on the session wall")
    class ToListResponse {

        @Test
        @DisplayName("Every field comes from the session or from the names, kinds and account the caller resolved")
        void sessionWithEveryField_carriesEveryField() {
            // Arrange: a session with every field set, and the values the caller resolved for the page.
            Session session = aSessionWithEveryField();
            SessionLink link = aTicketLink();
            UUID accountId = UUID.randomUUID();

            // Act
            SessionListResponse tile = sessionMapper.toListResponse(session, "oba", "Ada Lovelace", "ada-macbook",
                    "Bo Builder", List.of(link), UserKind.HUMAN, UserKind.AGENT, accountId, true);

            // Assert: the session's own fields.
            assertEquals(session.getId(), tile.id());
            assertEquals("session-1", tile.sessionId());
            assertEquals("Fix the login", tile.title());
            assertEquals(session.getRepositoryId(), tile.repositoryId());
            assertEquals(session.getUserId(), tile.userId());
            assertEquals(session.getMachineId(), tile.machineId());
            assertEquals(session.getIdentityConflictUserId(), tile.identityConflictUserId());
            assertEquals("feat/login", tile.branch());
            assertEquals("claude-opus", tile.model());
            assertEquals("2.1.0", tile.claudeCodeVersion());
            assertEquals("ada@example.com", tile.accountEmail());
            assertEquals("org-uuid-1", tile.accountOrganizationUuid());
            assertEquals("Korur", tile.accountOrganizationName());
            assertEquals("stripe_subscription", tile.billingType());
            assertEquals("team", tile.seatTier());
            assertEquals(Instant.parse("2026-12-01T08:05:00Z"), tile.startedAt());
            assertEquals(Instant.parse("2026-12-01T09:00:00Z"), tile.lastEventAt());
            assertTrue(tile.ended());
            assertEquals(42, tile.eventCount());
            assertEquals(List.of("login", "sso"), tile.features());
            assertEquals(CREATED_AT, tile.createdAt());
            // Assert: the values the caller resolved.
            assertEquals("oba", tile.repositoryName());
            assertEquals("Ada Lovelace", tile.userDisplayName());
            assertEquals(UserKind.HUMAN, tile.userKind());
            assertEquals("ada-macbook", tile.machineName());
            assertEquals("Bo Builder", tile.identityConflictUserDisplayName());
            assertEquals(UserKind.AGENT, tile.identityConflictUserKind());
            assertEquals(accountId, tile.accountId());
            assertTrue(tile.waiting());
            assertEquals(1, tile.links().size());
            assertEquals(link.getId(), tile.links().get(0).id());
        }
    }

    @Nested
    @DisplayName("Showing a session on its detail page")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field comes from the session, its child rows or the values the caller resolved")
        void sessionWithEveryField_carriesEveryField() {
            // Arrange: a session with every field set, one row of each kind and the resolved values.
            Session session = aSessionWithEveryField();
            SessionLink link = aTicketLink();
            SessionSubagent subagent = SessionSubagent.builder().agentId("agent-7").subagentType("Explore")
                    .model("claude-haiku").description("Find the login code")
                    .startedAt(Instant.parse("2026-12-01T08:10:00Z")).endedAt(Instant.parse("2026-12-01T08:12:00Z"))
                    .build();
            SessionSkillUse skillUse = SessionSkillUse.builder().skill("backend-mapper")
                    .source(SessionSkillUseSource.values()[0]).useCount(3)
                    .firstUsedAt(Instant.parse("2026-12-01T08:20:00Z")).build();
            SessionHandoffSnapshot handoff = SessionHandoffSnapshot.builder().path("login/backend.md")
                    .content(DONE_HANDOFF).capturedAt(Instant.parse("2026-12-01T08:50:00Z")).build();
            UUID accountId = UUID.randomUUID();

            // Act
            SessionDetailResponse detail = sessionMapper.toDetailResponse(session, "oba", "Ada Lovelace",
                    "ada-macbook", "Bo Builder", List.of(link), List.of(subagent), List.of(skillUse),
                    List.of(handoff), 12, UserKind.HUMAN, UserKind.AGENT, accountId);

            // Assert: the session's own fields.
            assertEquals(session.getId(), detail.id());
            assertEquals("session-1", detail.sessionId());
            assertEquals("Fix the login", detail.title());
            assertEquals(session.getRepositoryId(), detail.repositoryId());
            assertEquals(session.getUserId(), detail.userId());
            assertEquals(session.getMachineId(), detail.machineId());
            assertEquals(session.getIdentityConflictUserId(), detail.identityConflictUserId());
            assertEquals("feat/login", detail.branch());
            assertEquals("claude-opus", detail.model());
            assertEquals("2.1.0", detail.claudeCodeVersion());
            assertEquals("ada@example.com", detail.accountEmail());
            assertEquals("org-uuid-1", detail.accountOrganizationUuid());
            assertEquals("Korur", detail.accountOrganizationName());
            assertEquals("stripe_subscription", detail.billingType());
            assertEquals("team", detail.seatTier());
            assertEquals(Instant.parse("2026-12-01T08:05:00Z"), detail.startedAt());
            assertEquals(Instant.parse("2026-12-01T09:00:00Z"), detail.lastEventAt());
            assertTrue(detail.ended());
            assertEquals(42, detail.eventCount());
            assertEquals(List.of("login", "sso"), detail.features());
            assertEquals("Login fix", detail.sessionTitle());
            assertEquals("Fix the login page", detail.firstPrompt());
            assertEquals("/Users/ada/oba", detail.cwd());
            assertEquals("ada@korur.com", detail.gitAuthorEmail());
            assertEquals(session.getReleaseId(), detail.releaseId());
            assertEquals(SessionReleaseState.values()[0], detail.releaseState());
            assertEquals(SessionDeliveredBy.values()[0], detail.deliveredBy());
            assertEquals(CREATED_AT, detail.createdAt());
            assertEquals(UPDATED_AT, detail.updatedAt());
            // Assert: the values the caller resolved.
            assertEquals("oba", detail.repositoryName());
            assertEquals("Ada Lovelace", detail.userDisplayName());
            assertEquals(UserKind.HUMAN, detail.userKind());
            assertEquals("ada-macbook", detail.machineName());
            assertEquals("Bo Builder", detail.identityConflictUserDisplayName());
            assertEquals(UserKind.AGENT, detail.identityConflictUserKind());
            assertEquals(accountId, detail.accountId());
            assertEquals(12, detail.releaseNumber());
            assertEquals(link.getId(), detail.links().get(0).id());
            // Assert: the child rows, field by field.
            assertEquals(1, detail.subagents().size());
            assertEquals("agent-7", detail.subagents().get(0).agentId());
            assertEquals("Explore", detail.subagents().get(0).subagentType());
            assertEquals("claude-haiku", detail.subagents().get(0).model());
            assertEquals("Find the login code", detail.subagents().get(0).description());
            assertEquals(Instant.parse("2026-12-01T08:10:00Z"), detail.subagents().get(0).startedAt());
            assertEquals(Instant.parse("2026-12-01T08:12:00Z"), detail.subagents().get(0).endedAt());
            assertEquals(1, detail.skillUses().size());
            assertEquals("backend-mapper", detail.skillUses().get(0).skill());
            assertEquals(SessionSkillUseSource.values()[0], detail.skillUses().get(0).source());
            assertEquals(3, detail.skillUses().get(0).useCount());
            assertEquals(Instant.parse("2026-12-01T08:20:00Z"), detail.skillUses().get(0).firstUsedAt());
            assertEquals(1, detail.handoffs().size());
            assertEquals("login/backend.md", detail.handoffs().get(0).path());
            assertEquals("DONE", detail.handoffs().get(0).status());
            assertEquals(Instant.parse("2026-12-01T08:50:00Z"), detail.handoffs().get(0).capturedAt());
        }
    }

    @Nested
    @DisplayName("Showing one link of a session")
    class ToLinkResponse {

        @Test
        @DisplayName("Every field of the link is copied")
        void linkWithEveryField_carriesEveryField() {
            // Arrange
            SessionLink link = aTicketLink();

            // Act
            SessionLinkResponse linkResponse = sessionMapper.toLinkResponse(link);

            // Assert
            assertEquals(link.getId(), linkResponse.id());
            assertEquals(SessionLinkKind.values()[0], linkResponse.kind());
            assertEquals("OBA-238", linkResponse.reference());
            assertEquals("https://kazan.example.com/OBA-238", linkResponse.url());
            assertEquals(SessionLinkSource.values()[0], linkResponse.source());
            assertEquals(link.getCreatedBy(), linkResponse.createdBy());
            assertEquals(CREATED_AT, linkResponse.createdAt());
        }
    }

    @Nested
    @DisplayName("Showing the handoff files of a session with their text")
    class ToHandoffResponses {

        @Test
        @DisplayName("Each handoff keeps its order, its text and the status its text declares")
        void twoSnapshots_keepOrderTextAndStatus() {
            // Arrange: a finished handoff and one without a status line.
            SessionHandoffSnapshot done = SessionHandoffSnapshot.builder().path("a/backend.md").content(DONE_HANDOFF)
                    .capturedAt(Instant.parse("2026-12-01T08:50:00Z")).build();
            SessionHandoffSnapshot draft = SessionHandoffSnapshot.builder().path("b/frontend.md").content("# Draft\n")
                    .capturedAt(Instant.parse("2026-12-01T08:55:00Z")).build();

            // Act
            List<SessionHandoffResponse> handoffs = sessionMapper.toHandoffResponses(List.of(done, draft));

            // Assert
            assertEquals(2, handoffs.size());
            assertEquals("a/backend.md", handoffs.get(0).path());
            assertEquals("DONE", handoffs.get(0).status());
            assertEquals(DONE_HANDOFF, handoffs.get(0).content());
            assertEquals(Instant.parse("2026-12-01T08:50:00Z"), handoffs.get(0).capturedAt());
            assertEquals("b/frontend.md", handoffs.get(1).path());
            assertNull(handoffs.get(1).status());
        }
    }

    @Nested
    @DisplayName("Showing how many sessions a user or machine has")
    class ToCountSummaryResponse {

        @Test
        @DisplayName("The id, the count and the newest event are copied")
        void countedRow_carriesEveryField() {
            // Arrange
            UUID machineId = UUID.randomUUID();
            SessionCountProjection counted = mock(SessionCountProjection.class);
            when(counted.getId()).thenReturn(machineId);
            when(counted.getSessions()).thenReturn(7L);
            when(counted.getLastEventAt()).thenReturn(UPDATED_AT);

            // Act
            SessionCountSummaryResponse summary = sessionMapper.toCountSummaryResponse(counted);

            // Assert
            assertEquals(machineId, summary.id());
            assertEquals(7L, summary.sessions());
            assertEquals(UPDATED_AT, summary.lastEventAt());
        }
    }

    @Nested
    @DisplayName("Offering a user in the session filter")
    class ToFilterUserResponse {

        @Test
        @DisplayName("The user's id and name are copied")
        void user_carriesIdAndName() {
            // Arrange
            UUID userId = UUID.randomUUID();

            // Act
            SessionFilterUserResponse entry = sessionMapper.toFilterUserResponse(userId, "Ada Lovelace");

            // Assert
            assertEquals(userId, entry.id());
            assertEquals("Ada Lovelace", entry.displayName());
        }
    }

    @Nested
    @DisplayName("Offering a machine in the session filter")
    class ToFilterMachineResponse {

        @Test
        @DisplayName("The machine's id, name and user are copied")
        void machine_carriesIdNameAndUser() {
            // Arrange
            UUID machineId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            // Act
            SessionFilterMachineResponse entry = sessionMapper.toFilterMachineResponse(machineId, "ada-macbook", userId);

            // Assert
            assertEquals(machineId, entry.id());
            assertEquals("ada-macbook", entry.machineName());
            assertEquals(userId, entry.userId());
        }
    }

    @Nested
    @DisplayName("Offering the subscriptions in the session filter")
    class ToFilterSubscriptionResponses {

        @Test
        @DisplayName("Every field of each subscription is copied, in the given order")
        void subscription_carriesEveryField() {
            // Arrange
            SessionSubscriptionProjection subscription = mock(SessionSubscriptionProjection.class);
            when(subscription.getUuid()).thenReturn("org-uuid-1");
            when(subscription.getName()).thenReturn("Korur");
            when(subscription.getBillingType()).thenReturn("stripe_subscription");
            when(subscription.getSeatTier()).thenReturn("team");

            // Act
            List<SessionFilterSubscriptionResponse> entries =
                    sessionMapper.toFilterSubscriptionResponses(List.of(subscription));

            // Assert
            assertEquals(1, entries.size());
            assertEquals("org-uuid-1", entries.get(0).uuid());
            assertEquals("Korur", entries.get(0).name());
            assertEquals("stripe_subscription", entries.get(0).billingType());
            assertEquals("team", entries.get(0).seatTier());
        }
    }

    @Nested
    @DisplayName("Putting the session filter together")
    class ToFiltersResponse {

        @Test
        @DisplayName("The users, machines, models and subscriptions are kept as given")
        void options_areKeptAsGiven() {
            // Arrange
            SessionFilterUserResponse user = new SessionFilterUserResponse(UUID.randomUUID(), "Ada Lovelace");
            SessionFilterMachineResponse machine = new SessionFilterMachineResponse(UUID.randomUUID(), "ada-macbook",
                    user.id());
            SessionFilterSubscriptionResponse subscription = new SessionFilterSubscriptionResponse("org-uuid-1",
                    "Korur", "stripe_subscription", "team");

            // Act
            SessionFiltersResponse filters = sessionMapper.toFiltersResponse(List.of(user), List.of(machine),
                    List.of("claude-opus"), List.of(subscription));

            // Assert
            assertEquals(List.of(user), filters.users());
            assertEquals(List.of(machine), filters.machines());
            assertEquals(List.of("claude-opus"), filters.models());
            assertEquals(List.of(subscription), filters.subscriptions());
        }
    }

    @Nested
    @DisplayName("Telling a viewer that a session received new events")
    class ToUpdatedStreamResponse {

        @Test
        @DisplayName("The session id and the time of its newest event are copied")
        void update_carriesSessionAndTime() {
            // Act
            SessionUpdatedStreamResponse notice = sessionMapper.toUpdatedStreamResponse("session-1", UPDATED_AT);

            // Assert
            assertEquals("session-1", notice.sessionId());
            assertEquals(UPDATED_AT, notice.lastEventAt());
        }
    }

    @Nested
    @DisplayName("Replaying the events of a session as the recorder wrote them")
    class ToEventResponses {

        @Test
        @DisplayName("A subagent event gets its payload back with seq, at, event and agent_id")
        void subagentEvent_carriesItsAgentId() {
            // Arrange
            SessionEvent event = SessionEvent.builder().seq(5L).at(UPDATED_AT).event("PreToolUse")
                    .agentId("agent-7").payload(Map.of("tool_name", "Bash")).build();

            // Act
            List<Map<String, Object>> replay = sessionMapper.toEventResponses(List.of(event));

            // Assert
            assertEquals(Map.of("tool_name", "Bash", "seq", 5L, "at", UPDATED_AT.toString(), "event", "PreToolUse",
                    "agent_id", "agent-7"), replay.get(0));
        }

        @Test
        @DisplayName("An event of the main session has no agent_id key")
        void mainSessionEvent_hasNoAgentId() {
            // Arrange
            SessionEvent event = SessionEvent.builder().seq(1L).at(CREATED_AT).event("UserPromptSubmit")
                    .payload(Map.of("prompt", "Fix the login")).build();

            // Act
            List<Map<String, Object>> replay = sessionMapper.toEventResponses(List.of(event));

            // Assert
            assertFalse(replay.get(0).containsKey("agent_id"));
            assertEquals("UserPromptSubmit", replay.get(0).get("event"));
        }
    }

    private static Session aSessionWithEveryField() {
        Session session = Session.builder()
                .organizationId(UUID.randomUUID())
                .repositoryId(UUID.randomUUID())
                .userId(UUID.randomUUID())
                .machineId(UUID.randomUUID())
                .sessionId("session-1")
                .title("Fix the login")
                .sessionTitle("Login fix")
                .firstPrompt("Fix the login page")
                .branch("feat/login")
                .cwd("/Users/ada/oba")
                .model("claude-opus")
                .claudeCodeVersion("2.1.0")
                .accountEmail("ada@example.com")
                .accountOrganizationUuid("org-uuid-1")
                .accountOrganizationName("Korur")
                .billingType("stripe_subscription")
                .seatTier("team")
                .gitAuthorEmail("ada@korur.com")
                .identityConflictUserId(UUID.randomUUID())
                .startedAt(Instant.parse("2026-12-01T08:05:00Z"))
                .lastEventAt(Instant.parse("2026-12-01T09:00:00Z"))
                .ended(true)
                .eventCount(42)
                .features(new ArrayList<>(List.of("login", "sso")))
                .releaseId(UUID.randomUUID())
                .releaseState(SessionReleaseState.values()[0])
                .deliveredBy(SessionDeliveredBy.values()[0])
                .build();
        session.setId(UUID.randomUUID());
        ReflectionTestUtils.setField(session, "createdAt", CREATED_AT);
        ReflectionTestUtils.setField(session, "updatedAt", UPDATED_AT);
        return session;
    }

    private static SessionLink aTicketLink() {
        SessionLink link = SessionLink.builder()
                .kind(SessionLinkKind.values()[0])
                .reference("OBA-238")
                .url("https://kazan.example.com/OBA-238")
                .source(SessionLinkSource.values()[0])
                .createdBy(UUID.randomUUID())
                .build();
        link.setId(UUID.randomUUID());
        ReflectionTestUtils.setField(link, "createdAt", CREATED_AT);
        return link;
    }
}
