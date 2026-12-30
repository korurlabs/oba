package com.korur.oba.apps.skills.session.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.impl.SkillsUserQueryServiceImpl;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.dto.projection.SessionCountProjection;
import com.korur.oba.apps.skills.session.dto.projection.SessionMachineUserProjection;
import com.korur.oba.apps.skills.session.dto.projection.SessionSubscriptionProjection;
import com.korur.oba.apps.skills.session.dto.response.SessionCountSummaryResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionDetailResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionFiltersResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionLinkResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionListResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionUpdatedStreamResponse;
import com.korur.oba.apps.skills.session.dto.response.embedded.SessionFilterMachineResponse;
import com.korur.oba.apps.skills.session.dto.response.embedded.SessionFilterUserResponse;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.entity.SessionEvent;
import com.korur.oba.apps.skills.session.entity.SessionHandoffSnapshot;
import com.korur.oba.apps.skills.session.entity.SessionLink;
import com.korur.oba.apps.skills.session.entity.SessionSkillUse;
import com.korur.oba.apps.skills.session.entity.SessionSubagent;
import com.korur.oba.apps.skills.session.enums.SessionDeliveredBy;
import com.korur.oba.apps.skills.session.event.SessionUpdatedEvent;
import com.korur.oba.apps.skills.session.enums.SessionLinkKind;
import com.korur.oba.apps.skills.session.enums.SessionLinkSource;
import com.korur.oba.apps.skills.session.enums.SessionReleaseState;
import com.korur.oba.apps.skills.session.enums.SessionSkillUseSource;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Every field a session response carries is copied from the session, from the repositories, users and
 * release the mapper looks up once per page, or from the values the caller read for the page, so a field
 * left out of the mapper fails here.
 */
@ExtendWith(MockitoExtension.class)
class SessionMapperUnitTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-01T09:30:00Z");
    private static final String DONE_HANDOFF = "# Handoff\n\n**Status:** DONE\n\n## Scope\n";

    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private ReleaseQueryService releaseQueryService;

    @InjectMocks
    private SessionMapper sessionMapper;

    @Nested
    @DisplayName("Showing a page of sessions as tiles on the session wall")
    class ToListResponses {

        @Test
        @DisplayName("A person who left keeps their name and kind on the sessions they ran")
        void userWhoLeft_keepsNameAndKind() {
            // Arrange: a session whose user was deleted since, read through the user lookup itself, which finds
            // deleted users too.
            Session session = aSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "session-1");
            User userWhoLeft = User.builder().id(session.getUserId()).kind(UserKind.HUMAN).email("ada@example.com")
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            userWhoLeft.setDeleted(true);
            UserQueryService userQueryService = mock(UserQueryService.class);
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(session.getOrganizationId(),
                    Set.of(session.getUserId())))
                    .thenReturn(List.of(userWhoLeft));
            SkillsUserQueryService userLookup = new SkillsUserQueryServiceImpl(userQueryService,
                    mock(OrganizationMemberQueryService.class), mock(LoggingService.class));
            SessionMapper mapperOverTheUserLookup = new SessionMapper(repositoryQueryService, userLookup,
                    releaseQueryService);

            // Act
            List<SessionListResponse> rows = mapperOverTheUserLookup.toListResponses(List.of(session), Map.of(),
                    Map.of(), List.of(), Set.of());

            // Assert: the user is still named and still marked as a person.
            SessionListResponse row = rows.getFirst();
            assertEquals("Ada Lovelace", row.userDisplayName());
            assertEquals(UserKind.HUMAN, row.userKind());
        }

        @Test
        @DisplayName("Every field comes from the session, the lookups or the values the caller read")
        void sessionWithEveryField_carriesEveryField() {
            // Arrange: a session with every field set, the lookups of the page and the caller's values.
            Session session = aSessionWithEveryField();
            SessionLink link = aTicketLink(session);
            UUID accountId = UUID.randomUUID();
            whenPageLookups(session);

            // Act
            List<SessionListResponse> tiles = sessionMapper.toListResponses(List.of(session),
                    Map.of(session.getMachineId(), "ada-macbook"), Map.of(session.getId(), accountId), List.of(link),
                    Set.of("session-1"));

            // Assert: the session's own fields.
            assertEquals(1, tiles.size());
            SessionListResponse tile = tiles.getFirst();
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
            // Assert: the names and kinds the mapper looked up.
            assertEquals("oba", tile.repositoryName());
            assertEquals("Ada Lovelace", tile.userDisplayName());
            assertEquals(UserKind.HUMAN, tile.userKind());
            assertEquals("Bo Builder", tile.identityConflictUserDisplayName());
            assertEquals(UserKind.AGENT, tile.identityConflictUserKind());
            // Assert: the values the caller read.
            assertEquals("ada-macbook", tile.machineName());
            assertEquals(accountId, tile.accountId());
            assertTrue(tile.waiting());
            assertEquals(1, tile.links().size());
            assertEquals(link.getId(), tile.links().getFirst().id());
        }

        @Test
        @DisplayName("A page of three sessions reads the repositories once, the names once and the kinds once")
        void threeSessions_readEachKindOnce() {
            // Arrange: three sessions of one organization, two of them in the same repository and of the same user.
            UUID organizationId = UUID.randomUUID();
            UUID repositoryId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            Session first = aSession(organizationId, repositoryId, userId, "session-a");
            Session second = aSession(organizationId, repositoryId, userId, "session-b");
            Session third = aSession(organizationId, null, UUID.randomUUID(), "session-c");
            SessionLink secondLink = aTicketLink(second);
            when(repositoryQueryService.getEntitiesByIds(organizationId, Set.of(repositoryId)))
                    .thenReturn(List.of(aRepository(repositoryId, "oba")));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId,
                    Set.of(userId, third.getUserId())))
                    .thenReturn(Map.of(userId, "Ada Lovelace"));
            when(skillsUserQueryService.getKinds(organizationId, Set.of(userId, third.getUserId())))
                    .thenReturn(Map.of(userId, UserKind.HUMAN));

            // Act
            List<SessionListResponse> tiles = sessionMapper.toListResponses(List.of(first, second, third), Map.of(),
                    Map.of(), List.of(secondLink), Set.of("session-c"));

            // Assert: one lookup per kind for the whole page.
            verify(repositoryQueryService, times(1)).getEntitiesByIds(any(), any());
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(any(), any());
            verify(skillsUserQueryService, times(1)).getKinds(eq(organizationId), any());
            verifyNoInteractions(releaseQueryService);
            // Assert: each value lands on its own tile, in the page's order.
            assertEquals(List.of("session-a", "session-b", "session-c"),
                    List.of(tiles.get(0).sessionId(), tiles.get(1).sessionId(), tiles.get(2).sessionId()));
            assertEquals("oba", tiles.get(0).repositoryName());
            assertNull(tiles.get(2).repositoryName());
            assertNull(tiles.get(2).userDisplayName());
            assertNull(tiles.get(0).identityConflictUserKind());
            assertTrue(tiles.get(0).links().isEmpty());
            assertEquals(secondLink.getId(), tiles.get(1).links().getFirst().id());
            assertFalse(tiles.get(0).waiting());
            assertTrue(tiles.get(2).waiting());
        }
    }

    @Nested
    @DisplayName("Showing a session on its detail page")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field comes from the session, its child rows, the lookups or the caller's values")
        void sessionWithEveryField_carriesEveryField() {
            // Arrange: a session with every field set, one row of each kind, the lookups and the caller's values.
            Session session = aSessionWithEveryField();
            SessionLink link = aTicketLink(session);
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
            whenPageLookups(session);
            when(releaseQueryService.getEntityById(session.getOrganizationId(), session.getReleaseId()))
                    .thenReturn(Release.builder().number(12).build());

            // Act
            SessionDetailResponse detail = sessionMapper.toDetailResponse(session, "ada-macbook", accountId,
                    List.of(link), List.of(subagent), List.of(skillUse), List.of(handoff));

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
            // Assert: the names, kinds and release number the mapper looked up.
            assertEquals("oba", detail.repositoryName());
            assertEquals("Ada Lovelace", detail.userDisplayName());
            assertEquals(UserKind.HUMAN, detail.userKind());
            assertEquals("Bo Builder", detail.identityConflictUserDisplayName());
            assertEquals(UserKind.AGENT, detail.identityConflictUserKind());
            assertEquals(12, detail.releaseNumber());
            // Assert: the values the caller read.
            assertEquals("ada-macbook", detail.machineName());
            assertEquals(accountId, detail.accountId());
            assertEquals(link.getId(), detail.links().getFirst().id());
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

        @Test
        @DisplayName("A session that has not shipped in a release reads no release")
        void unreleasedSession_readsNoRelease() {
            // Arrange
            Session session = aSession(UUID.randomUUID(), null, UUID.randomUUID(), "session-x");

            // Act
            SessionDetailResponse detail = sessionMapper.toDetailResponse(session, null, null, List.of(), List.of(),
                    List.of(), List.of());

            // Assert
            assertNull(detail.releaseNumber());
            assertNull(detail.repositoryName());
            verifyNoInteractions(releaseQueryService);
        }
    }

    private void whenPageLookups(Session session) {
        when(repositoryQueryService.getEntitiesByIds(session.getOrganizationId(), Set.of(session.getRepositoryId())))
                .thenReturn(List.of(aRepository(session.getRepositoryId(), "oba")));
        Set<UUID> userIds = Set.of(session.getUserId(), session.getIdentityConflictUserId());
        when(skillsUserQueryService.getDisplayNamesIncludingDeleted(session.getOrganizationId(), userIds))
                .thenReturn(Map.of(session.getUserId(), "Ada Lovelace", session.getIdentityConflictUserId(), "Bo Builder"));
        when(skillsUserQueryService.getKinds(session.getOrganizationId(), userIds))
                .thenReturn(Map.of(session.getUserId(), UserKind.HUMAN, session.getIdentityConflictUserId(), UserKind.AGENT));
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
    @DisplayName("Putting the session filter together")
    class ToFiltersResponse {

        @Test
        @DisplayName("Every option comes from the session rows, the names the mapper read or the machine names given")
        void sessionRows_becomeEveryOption() {
            // Arrange: two users, one no longer found; a machine of each, the second one reported twice with a
            // different user; a model and a subscription.
            UUID organizationId = UUID.randomUUID();
            UUID adaId = UUID.randomUUID();
            UUID goneId = UUID.randomUUID();
            UUID laptopId = UUID.randomUUID();
            UUID desktopId = UUID.randomUUID();
            SessionMachineUserProjection laptop = aMachineRow(laptopId, adaId);
            SessionMachineUserProjection desktop = aMachineRow(desktopId, goneId);
            SessionMachineUserProjection desktopAgain = aMachineRow(desktopId, adaId);
            SessionSubscriptionProjection subscription = aSubscription();
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, List.of(goneId, adaId)))
                    .thenReturn(Map.of(adaId, "Ada Lovelace"));

            // Act
            SessionFiltersResponse filters = sessionMapper.toFiltersResponse(organizationId, List.of(goneId, adaId),
                    List.of(desktop, laptop, desktopAgain), Map.of(laptopId, "ada-laptop", desktopId, "Build box"),
                    List.of("claude-opus"), List.of(subscription));

            // Assert: the users by name, the user no longer found last without a name.
            assertEquals(List.of(new SessionFilterUserResponse(adaId, "Ada Lovelace"),
                    new SessionFilterUserResponse(goneId, null)), filters.users());
            // Assert: each machine once, by name regardless of case, with the user of its first row.
            assertEquals(List.of(new SessionFilterMachineResponse(laptopId, "ada-laptop", adaId),
                    new SessionFilterMachineResponse(desktopId, "Build box", goneId)), filters.machines());
            // Assert: the models as read, and every field of the subscription.
            assertEquals(List.of("claude-opus"), filters.models());
            assertEquals(1, filters.subscriptions().size());
            assertEquals("org-uuid-1", filters.subscriptions().getFirst().uuid());
            assertEquals("Korur", filters.subscriptions().getFirst().name());
            assertEquals("stripe_subscription", filters.subscriptions().getFirst().billingType());
            assertEquals("team", filters.subscriptions().getFirst().seatTier());
        }

        @Test
        @DisplayName("A person offered as a user and as the user of two machines is read once")
        void samePersonOnTwoMachines_isReadOnce() {
            // Arrange: Ada is a user of the sessions and the user of both machines.
            UUID organizationId = UUID.randomUUID();
            UUID adaId = UUID.randomUUID();
            UUID laptopId = UUID.randomUUID();
            UUID desktopId = UUID.randomUUID();
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, List.of(adaId)))
                    .thenReturn(Map.of(adaId, "Ada Lovelace"));

            // Act
            SessionFiltersResponse filters = sessionMapper.toFiltersResponse(organizationId, List.of(adaId),
                    List.of(aMachineRow(laptopId, adaId), aMachineRow(desktopId, adaId)),
                    Map.of(laptopId, "ada-laptop", desktopId, "ada-desktop"), List.of(), List.of());

            // Assert: the names are read in one lookup, and Ada is offered once.
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(any(), any());
            assertEquals(List.of(new SessionFilterUserResponse(adaId, "Ada Lovelace")), filters.users());
            assertEquals(2, filters.machines().size());
        }

        @Test
        @DisplayName("An organization without sessions offers no options")
        void noSessions_offerNoOptions() {
            // Act
            SessionFiltersResponse filters = sessionMapper.toFiltersResponse(UUID.randomUUID(), List.of(), List.of(),
                    Map.of(), List.of(), List.of());

            // Assert
            assertTrue(filters.users().isEmpty());
            assertTrue(filters.machines().isEmpty());
            assertTrue(filters.models().isEmpty());
            assertTrue(filters.subscriptions().isEmpty());
        }
    }

    @Nested
    @DisplayName("Telling a viewer that a session received new events")
    class ToUpdatedStreamResponse {

        @Test
        @DisplayName("The session id and the time of its newest event are copied")
        void update_carriesSessionAndTime() {
            // Arrange: the event a change of the session published.
            SessionUpdatedEvent event = new SessionUpdatedEvent(UUID.randomUUID(), "session-1", UUID.randomUUID(),
                    UPDATED_AT);

            // Act
            SessionUpdatedStreamResponse notice = sessionMapper.toUpdatedStreamResponse(event);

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

    private static Session aSession(UUID organizationId, UUID repositoryId, UUID userId, String sessionId) {
        Session session = Session.builder()
                .organizationId(organizationId)
                .repositoryId(repositoryId)
                .userId(userId)
                .machineId(UUID.randomUUID())
                .sessionId(sessionId)
                .features(new ArrayList<>())
                .build();
        session.setId(UUID.randomUUID());
        return session;
    }

    private static SessionMachineUserProjection aMachineRow(UUID machineId, UUID userId) {
        return new MachineRow(machineId, userId);
    }

    /** One machine row of the session table, as the distinct machine query returns it. */
    private record MachineRow(UUID getMachineId, UUID getUserId) implements SessionMachineUserProjection {
    }

    private static SessionSubscriptionProjection aSubscription() {
        SessionSubscriptionProjection subscription = mock(SessionSubscriptionProjection.class);
        when(subscription.getUuid()).thenReturn("org-uuid-1");
        when(subscription.getName()).thenReturn("Korur");
        when(subscription.getBillingType()).thenReturn("stripe_subscription");
        when(subscription.getSeatTier()).thenReturn("team");
        return subscription;
    }

    private static Repository aRepository(UUID repositoryId, String name) {
        Repository repository = Repository.builder().name(name).build();
        repository.setId(repositoryId);
        return repository;
    }

    private static SessionLink aTicketLink() {
        return aTicketLink(null);
    }

    private static SessionLink aTicketLink(Session session) {
        SessionLink link = SessionLink.builder()
                .session(session)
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
