package com.korur.oba.apps.skills.machine.mapper;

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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.account.entity.Account;
import com.korur.oba.apps.skills.account.enums.AccountProvider;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.machine.dto.projection.MachineAccountSummaryProjection;
import com.korur.oba.apps.skills.machine.dto.projection.MachineUserSummaryProjection;
import com.korur.oba.apps.skills.machine.dto.response.MachineAccountSummaryResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineCreatedResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineTokenCreatedResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineUserSummaryResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageSharedResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageWindowResponse;
import com.korur.oba.apps.skills.machine.entity.Machine;
import com.korur.oba.apps.skills.machine.entity.MachineUsageSnapshot;
import com.korur.oba.apps.skills.machine.enums.MachineStatus;
import com.korur.oba.apps.skills.machine.enums.MachineUsageState;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.dojo.security.token.enums.ApiTokenKind;
import com.korur.oba.dojo.security.token.service.ApiTokenQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.identity.enums.AgentRole;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Every field a machine response carries is copied from the machine, from the live token and membership the
 * mapper looks up once per list, or from the usage and session counts the caller passes in. A machine names
 * the kind of its user, so a member who cannot read the agent list still sees that a machine belongs to an
 * agent and under which name.
 */
@ExtendWith(MockitoExtension.class)
class MachineMapperUnitTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-01T09:30:00Z");
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant WINDOW_RESET_BEFORE = Instant.parse("2026-12-01T09:45:00Z");
    private static final Instant WINDOW_RESETS_LATER = Instant.parse("2026-12-03T08:00:00Z");

    @Mock
    private ApiTokenQueryService apiTokenQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;

    @InjectMocks
    private MachineMapper machineMapper;

    @Nested
    @DisplayName("Showing the machines of a list")
    class ToResponses {

        @Test
        @DisplayName("Every field comes from the machine, its account and user, the lookups or the caller's values")
        void machineWithEveryField_carriesEveryField() {
            // Arrange: a person's machine with an account, a live token, usage and a session count.
            Machine machine = aMachine(aPerson(), "ada-macbook");
            Account account = anAccount();
            machine.setAccount(account);
            machine.setClaudeCodeVersion("2.1.0");
            machine.setStatus(MachineStatus.ACTIVE);
            machine.setLastSeenAt(Instant.parse("2026-12-01T09:00:00Z"));
            ApiToken token = aToken(machine);
            MachineUsageResponse usage = MachineUsageResponse.builder().state(MachineUsageState.NO_SNAPSHOT).build();
            when(apiTokenQueryService.findLive(ApiTokenKind.SKILLS_MACHINE, List.of(machine.getId())))
                    .thenReturn(List.of(token));
            when(skillsUserQueryService.getMemberStatuses(machine.getOrganizationId(),
                    Set.of(machine.getUser().getId())))
                    .thenReturn(Map.of(machine.getUser().getId(), OrganizationMemberStatus.ACTIVE));

            // Act: the machine list shows the machine.
            List<MachineResponse> responses = machineMapper.toResponses(List.of(machine),
                    Map.of(machine.getId(), usage), Map.of(machine.getId(), 4L));

            // Assert: the machine and its user.
            assertEquals(1, responses.size());
            MachineResponse response = responses.getFirst();
            assertEquals(machine.getId(), response.id());
            assertEquals(machine.getUser().getId(), response.userId());
            assertEquals("Ada Lovelace", response.userDisplayName());
            assertEquals(UserKind.HUMAN, response.userKind());
            assertEquals("ada-macbook", response.machineName());
            assertEquals("2.1.0", response.claudeCodeVersion());
            assertEquals(MachineStatus.ACTIVE, response.status());
            assertEquals(Instant.parse("2026-12-01T09:00:00Z"), response.lastSeenAt());
            assertEquals(CREATED_AT, response.createdAt());
            assertEquals(UPDATED_AT, response.updatedAt());
            // Assert: the account, field by field.
            assertEquals(account.getId(), response.account().id());
            assertEquals(AccountProvider.CLAUDE, response.account().provider());
            assertEquals("ada@example.com", response.account().accountEmail());
            assertEquals("org-uuid-1", response.account().accountOrganizationUuid());
            assertEquals("Korur", response.account().accountOrganizationName());
            assertEquals("stripe_subscription", response.account().billingType());
            assertEquals("claude_team", response.account().organizationType());
            assertEquals("team", response.account().seatTier());
            // Assert: the token, without its secret.
            assertEquals(token.getId(), response.token().id());
            assertEquals("oba_skills_ab12", response.token().tokenPrefix());
            assertEquals(CREATED_AT, response.token().createdAt());
            assertEquals(Instant.parse("2026-12-01T08:40:00Z"), response.token().lastUsedAt());
            assertEquals(Instant.parse("2027-12-01T08:00:00Z"), response.token().expiresAt());
            // Assert: the caller's values and the membership looked up.
            assertSame(usage, response.usage());
            assertEquals(4L, response.sessionCount());
            assertEquals(OrganizationMemberStatus.ACTIVE, response.memberStatus());
        }

        @Test
        @DisplayName("A list of three machines reads the tokens once and the memberships once")
        void threeMachines_readTokensAndMembershipsOnce() {
            // Arrange: two machines of one person and one of another, in one organization.
            UUID organizationId = UUID.randomUUID();
            User ada = aPerson();
            User bo = aPerson();
            Machine first = aMachine(ada, "ada-macbook", organizationId);
            Machine second = aMachine(ada, "ada-imac", organizationId);
            Machine third = aMachine(bo, "bo-laptop", organizationId);
            ApiToken token = aToken(second);
            when(apiTokenQueryService.findLive(ApiTokenKind.SKILLS_MACHINE,
                    List.of(first.getId(), second.getId(), third.getId()))).thenReturn(List.of(token));
            when(skillsUserQueryService.getMemberStatuses(organizationId, Set.of(ada.getId(), bo.getId())))
                    .thenReturn(Map.of(ada.getId(), OrganizationMemberStatus.ACTIVE));

            // Act: the machine list shows the three machines.
            List<MachineResponse> responses = machineMapper.toResponses(List.of(first, second, third), Map.of(),
                    Map.of());

            // Assert: one lookup per kind, and each value lands on its own machine, in the list's order.
            verify(apiTokenQueryService, times(1)).findLive(any(), any());
            verify(skillsUserQueryService, times(1)).getMemberStatuses(any(), any());
            assertEquals(List.of(first.getId(), second.getId(), third.getId()),
                    List.of(responses.get(0).id(), responses.get(1).id(), responses.get(2).id()));
            assertNull(responses.get(0).token());
            assertEquals(token.getId(), responses.get(1).token().id());
            assertEquals(OrganizationMemberStatus.ACTIVE, responses.get(1).memberStatus());
            assertNull(responses.get(2).memberStatus());
        }

        @Test
        @DisplayName("A person with two machines on the list is asked about once")
        void samePersonOnTwoMachines_isAskedAboutOnce() {
            // Arrange: one person has two machines on the list.
            UUID organizationId = UUID.randomUUID();
            User ada = aPerson();
            Machine first = aMachine(ada, "ada-macbook", organizationId);
            Machine second = aMachine(ada, "ada-imac", organizationId);
            when(apiTokenQueryService.findLive(ApiTokenKind.SKILLS_MACHINE, List.of(first.getId(), second.getId())))
                    .thenReturn(List.of());
            when(skillsUserQueryService.getMemberStatuses(organizationId, Set.of(ada.getId())))
                    .thenReturn(Map.of(ada.getId(), OrganizationMemberStatus.ACTIVE));

            // Act: the machine list shows both machines.
            List<MachineResponse> responses = machineMapper.toResponses(List.of(first, second), Map.of(), Map.of());

            // Assert: the person is asked about once, and both machines show the person and the membership.
            verify(skillsUserQueryService, times(1)).getMemberStatuses(organizationId, Set.of(ada.getId()));
            assertEquals(ada.getId(), responses.get(0).userId());
            assertEquals(ada.getId(), responses.get(1).userId());
            assertEquals(OrganizationMemberStatus.ACTIVE, responses.get(0).memberStatus());
            assertEquals(OrganizationMemberStatus.ACTIVE, responses.get(1).memberStatus());
        }

        @Test
        @DisplayName("An empty list asks nothing about tokens")
        void emptyList_readsNoTokens() {
            // Arrange: an organization without machines names no organization and no users to the membership lookup.
            when(skillsUserQueryService.getMemberStatuses(null, Set.of())).thenReturn(Map.of());

            // Act: the machine list shows no machines.
            List<MachineResponse> responses = machineMapper.toResponses(List.of(), Map.of(), Map.of());

            // Assert: no rows, and no token was read.
            assertTrue(responses.isEmpty());
            verifyNoInteractions(apiTokenQueryService);
        }
    }

    @Nested
    @DisplayName("Showing a machine on its page")
    class ToResponse {

        @Test
        @DisplayName("Every field comes from the machine, its account and user, the lookups or the caller's values")
        void machineWithEveryField_carriesEveryField() {
            // Arrange: a person's machine with an account, a live token, usage and a session count.
            Machine machine = aMachine(aPerson(), "ada-macbook");
            Account account = anAccount();
            machine.setAccount(account);
            machine.setClaudeCodeVersion("2.1.0");
            machine.setStatus(MachineStatus.ACTIVE);
            machine.setLastSeenAt(Instant.parse("2026-12-01T09:00:00Z"));
            ApiToken token = aToken(machine);
            MachineUsageResponse usage = MachineUsageResponse.builder().state(MachineUsageState.NO_SNAPSHOT).build();
            when(apiTokenQueryService.findLive(ApiTokenKind.SKILLS_MACHINE, List.of(machine.getId())))
                    .thenReturn(List.of(token));
            when(skillsUserQueryService.getMemberStatuses(machine.getOrganizationId(),
                    List.of(machine.getUser().getId())))
                    .thenReturn(Map.of(machine.getUser().getId(), OrganizationMemberStatus.ACTIVE));

            // Act: the machine page shows the machine.
            MachineResponse response = machineMapper.toResponse(machine, usage, 2L);

            // Assert: the machine and its user.
            assertEquals(machine.getId(), response.id());
            assertEquals(machine.getUser().getId(), response.userId());
            assertEquals("Ada Lovelace", response.userDisplayName());
            assertEquals(UserKind.HUMAN, response.userKind());
            assertEquals("ada-macbook", response.machineName());
            assertEquals("2.1.0", response.claudeCodeVersion());
            assertEquals(MachineStatus.ACTIVE, response.status());
            assertEquals(Instant.parse("2026-12-01T09:00:00Z"), response.lastSeenAt());
            assertEquals(CREATED_AT, response.createdAt());
            assertEquals(UPDATED_AT, response.updatedAt());
            // Assert: the account, field by field.
            assertEquals(account.getId(), response.account().id());
            assertEquals(AccountProvider.CLAUDE, response.account().provider());
            assertEquals("ada@example.com", response.account().accountEmail());
            assertEquals("org-uuid-1", response.account().accountOrganizationUuid());
            assertEquals("Korur", response.account().accountOrganizationName());
            assertEquals("stripe_subscription", response.account().billingType());
            assertEquals("claude_team", response.account().organizationType());
            assertEquals("team", response.account().seatTier());
            // Assert: the token, without its secret.
            assertEquals(token.getId(), response.token().id());
            assertEquals("oba_skills_ab12", response.token().tokenPrefix());
            assertEquals(CREATED_AT, response.token().createdAt());
            assertEquals(Instant.parse("2026-12-01T08:40:00Z"), response.token().lastUsedAt());
            assertEquals(Instant.parse("2027-12-01T08:00:00Z"), response.token().expiresAt());
            // Assert: the caller's values and the membership looked up.
            assertSame(usage, response.usage());
            assertEquals(2L, response.sessionCount());
            assertEquals(OrganizationMemberStatus.ACTIVE, response.memberStatus());
        }

        @Test
        @DisplayName("A machine without an account or a live token shows neither")
        void machineWithoutAccountOrToken_showsNeither() {
            // Arrange: a machine that never reported an account and whose token was revoked.
            Machine machine = aMachine(aPerson(), "ada-macbook");
            theMachineHasNoTokenAndItsUserIs(machine, OrganizationMemberStatus.ACTIVE);

            // Act: the machine page shows the machine to a reader who may not see its sessions.
            MachineResponse response = machineMapper.toResponse(machine, null, null);

            // Assert: no account, no token and no session count.
            assertNull(response.account());
            assertNull(response.token());
            assertNull(response.sessionCount());
        }

        @Test
        @DisplayName("An agent's machine is marked as an agent's and shows the agent's name")
        void agentsMachine_isAgentWithTheAgentsName() {
            // Arrange: a machine of an agent named Scout.
            User agent = User.builder()
                    .email("agent@agents.oba.invalid")
                    .kind(UserKind.AGENT)
                    .profile(UserProfile.builder().firstName("Scout").build())
                    .agentDetail(UserAgentDetail.builder()
                            .role(AgentRole.CYBERSECURITY_ENGINEER)
                            .flow(AgentFlow.ROUTINE)
                            .provider(AgentProvider.ANTHROPIC)
                            .organizationId(UUID.randomUUID())
                            .build())
                    .build();
            agent.setId(UUID.randomUUID());
            Machine machine = aMachine(agent, "cloud");
            theMachineHasNoTokenAndItsUserIs(machine, OrganizationMemberStatus.ACTIVE);

            // Act: the machine page shows the machine.
            MachineResponse response = machineMapper.toResponse(machine, null, null);

            // Assert: the machine names the agent, its kind and its name.
            assertEquals(agent.getId(), response.userId());
            assertEquals(UserKind.AGENT, response.userKind());
            assertEquals("Scout", response.userDisplayName());
        }

        @Test
        @DisplayName("The membership status in this organization is shown, not the user's platform status")
        void disabledMember_carriesTheMemberStatus() {
            // Arrange: the user may still sign in, but the membership here is disabled.
            User person = User.builder().email("bo@example.com").status(UserStatus.ACTIVE).build();
            person.setId(UUID.randomUUID());
            Machine machine = aMachine(person, "bo-laptop");
            theMachineHasNoTokenAndItsUserIs(machine, OrganizationMemberStatus.DISABLED);

            // Act: the machine page shows the machine.
            MachineResponse response = machineMapper.toResponse(machine, null, null);

            // Assert: the disabled membership shows.
            assertEquals(OrganizationMemberStatus.DISABLED, response.memberStatus());
        }

        @Test
        @DisplayName("A user who is no longer a member has no membership status")
        void removedMember_hasNoMemberStatus() {
            // Arrange: the machine's user left the organization, so the membership lookup finds nothing.
            User person = User.builder().email("cy@example.com").build();
            person.setId(UUID.randomUUID());
            Machine machine = aMachine(person, "cy-laptop");
            when(apiTokenQueryService.findLive(ApiTokenKind.SKILLS_MACHINE, List.of(machine.getId())))
                    .thenReturn(List.of());
            when(skillsUserQueryService.getMemberStatuses(machine.getOrganizationId(), List.of(person.getId())))
                    .thenReturn(Map.of());

            // Act: the machine page shows the machine.
            MachineResponse response = machineMapper.toResponse(machine, null, null);

            // Assert: no membership status.
            assertNull(response.memberStatus());
        }

        /** The machine has no live token, and its user holds this membership status in the organization. */
        private void theMachineHasNoTokenAndItsUserIs(Machine machine, OrganizationMemberStatus status) {
            when(apiTokenQueryService.findLive(ApiTokenKind.SKILLS_MACHINE, List.of(machine.getId())))
                    .thenReturn(List.of());
            when(skillsUserQueryService.getMemberStatuses(machine.getOrganizationId(),
                    List.of(machine.getUser().getId())))
                    .thenReturn(Map.of(machine.getUser().getId(), status));
        }
    }

    @Nested
    @DisplayName("Showing another machine on the same subscription")
    class ToUsageSharedResponse {

        @Test
        @DisplayName("The other machine's id and name are copied")
        void otherMachine_carriesIdAndName() {
            // Arrange
            Machine other = aMachine(aPerson(), "ada-imac");

            // Act
            MachineUsageSharedResponse shared = machineMapper.toUsageSharedResponse(other);

            // Assert
            assertEquals(other.getId(), shared.machineId());
            assertEquals("ada-imac", shared.machineName());
        }
    }

    @Nested
    @DisplayName("Showing the usage of a machine's subscription")
    class ToUsageResponse {

        @Test
        @DisplayName("A known usage shows when and by which machine it was reported, the machines sharing it and both windows")
        void reportedUsage_carriesEveryField() {
            // Arrange: two active machines on one subscription; the other one reported the usage before both resets.
            Machine machine = aMachine(aPerson(), "ada-macbook");
            machine.setAccount(anAccount());
            Machine reporter = aMachine(aPerson(), "ada-imac");
            MachineUsageSnapshot snapshot = aSnapshot(reporter, WINDOW_RESETS_LATER, WINDOW_RESETS_LATER);

            // Act: the machine shows its usage now.
            MachineUsageResponse usage = machineMapper.toUsageResponse(machine, snapshot, List.of(machine, reporter),
                    NOW);

            // Assert: the report, and the other machine as sharing the subscription, without the machine itself.
            assertEquals(MachineUsageState.KNOWN, usage.state());
            assertEquals(UPDATED_AT, usage.capturedAt());
            assertEquals(reporter.getId(), usage.reportedByMachineId());
            assertEquals("ada-imac", usage.reportedByMachineName());
            assertEquals(List.of(new MachineUsageSharedResponse(reporter.getId(), "ada-imac")), usage.sharedWith());
            // Assert: both windows, neither reset yet.
            assertEquals(new MachineUsageWindowResponse(new BigDecimal("12"), WINDOW_RESETS_LATER, false),
                    usage.fiveHour());
            assertEquals(new MachineUsageWindowResponse(new BigDecimal("40"), WINDOW_RESETS_LATER, false),
                    usage.sevenDay());
        }

        @Test
        @DisplayName("A window whose reset time has passed shows reset, without its old percentage")
        void windowPastItsReset_showsResetWithoutPercentage() {
            // Arrange: the five-hour window reset before now, the seven-day window resets later.
            Machine machine = aMachine(aPerson(), "ada-macbook");
            machine.setAccount(anAccount());
            MachineUsageSnapshot snapshot = aSnapshot(machine, WINDOW_RESET_BEFORE, WINDOW_RESETS_LATER);

            // Act: the machine shows its usage now.
            MachineUsageResponse usage = machineMapper.toUsageResponse(machine, snapshot, List.of(machine), NOW);

            // Assert: the five-hour window is reset without a percentage; the seven-day window keeps its own.
            assertEquals(new MachineUsageWindowResponse(null, WINDOW_RESET_BEFORE, true), usage.fiveHour());
            assertEquals(new MachineUsageWindowResponse(new BigDecimal("40"), WINDOW_RESETS_LATER, false),
                    usage.sevenDay());
            assertTrue(usage.sharedWith().isEmpty());
        }

        @Test
        @DisplayName("A machine that never reported its subscription has no account to show usage for")
        void machineWithoutSubscription_showsNoAccount() {
            // Arrange: a machine without a subscription and without a snapshot of its own.
            Machine machine = aMachine(aPerson(), "ada-macbook");

            // Act: the machine shows its usage now.
            MachineUsageResponse usage = machineMapper.toUsageResponse(machine, null, List.of(), NOW);

            // Assert: no account, no report and no windows.
            assertEquals(MachineUsageState.NO_ACCOUNT, usage.state());
            assertNull(usage.capturedAt());
            assertNull(usage.reportedByMachineId());
            assertNull(usage.reportedByMachineName());
            assertTrue(usage.sharedWith().isEmpty());
            assertNull(usage.fiveHour());
            assertNull(usage.sevenDay());
        }

        @Test
        @DisplayName("A subscription no machine reported usage for yet shows no snapshot")
        void subscriptionWithoutSnapshot_showsNoSnapshot() {
            // Arrange: a machine on a subscription that has no snapshot yet.
            Machine machine = aMachine(aPerson(), "ada-macbook");
            machine.setAccount(anAccount());

            // Act: the machine shows its usage now.
            MachineUsageResponse usage = machineMapper.toUsageResponse(machine, null, List.of(machine), NOW);

            // Assert: no snapshot, no report and no windows.
            assertEquals(MachineUsageState.NO_SNAPSHOT, usage.state());
            assertNull(usage.capturedAt());
            assertNull(usage.reportedByMachineId());
            assertNull(usage.fiveHour());
            assertNull(usage.sevenDay());
        }
    }

    @Nested
    @DisplayName("Showing the usage of a subscription on the account list and page")
    class ToAccountUsageResponse {

        @Test
        @DisplayName("A known usage shows when and by which machine it was reported and both windows, shared with no machine")
        void reportedUsage_carriesEveryField() {
            // Arrange: a machine reported the subscription's usage; the five-hour window reset before now.
            Machine reporter = aMachine(aPerson(), "ada-imac");
            MachineUsageSnapshot snapshot = aSnapshot(reporter, WINDOW_RESET_BEFORE, WINDOW_RESETS_LATER);

            // Act: the account shows its usage now.
            MachineUsageResponse usage = machineMapper.toAccountUsageResponse(snapshot, NOW);

            // Assert: every field.
            assertEquals(MachineUsageState.KNOWN, usage.state());
            assertEquals(UPDATED_AT, usage.capturedAt());
            assertEquals(reporter.getId(), usage.reportedByMachineId());
            assertEquals("ada-imac", usage.reportedByMachineName());
            assertTrue(usage.sharedWith().isEmpty());
            assertEquals(new MachineUsageWindowResponse(null, WINDOW_RESET_BEFORE, true), usage.fiveHour());
            assertEquals(new MachineUsageWindowResponse(new BigDecimal("40"), WINDOW_RESETS_LATER, false),
                    usage.sevenDay());
        }

        @Test
        @DisplayName("A subscription no machine reported usage for yet shows no snapshot")
        void noSnapshot_showsNoSnapshot() {
            // Act: the account shows its usage now.
            MachineUsageResponse usage = machineMapper.toAccountUsageResponse(null, NOW);

            // Assert: no snapshot, no report and no windows.
            assertEquals(MachineUsageState.NO_SNAPSHOT, usage.state());
            assertNull(usage.capturedAt());
            assertNull(usage.reportedByMachineId());
            assertNull(usage.reportedByMachineName());
            assertTrue(usage.sharedWith().isEmpty());
            assertNull(usage.fiveHour());
            assertNull(usage.sevenDay());
        }
    }

    @Nested
    @DisplayName("Naming the machine a request authenticated as")
    class ToPrincipal {

        @Test
        @DisplayName("The organization, user, machine, token and machine name are copied")
        void machineAndToken_carryEveryField() {
            // Arrange
            Machine machine = aMachine(aPerson(), "ada-macbook");
            UUID tokenId = UUID.randomUUID();

            // Act
            MachinePrincipal principal = machineMapper.toPrincipal(machine, tokenId);

            // Assert
            assertEquals(machine.getOrganizationId(), principal.organizationId());
            assertEquals(machine.getUser().getId(), principal.userId());
            assertEquals(machine.getId(), principal.machineId());
            assertEquals(tokenId, principal.tokenId());
            assertEquals("ada-macbook", principal.machineName());
        }
    }

    @Nested
    @DisplayName("Answering a new machine with its token secret")
    class ToCreatedResponse {

        @Test
        @DisplayName("The machine as its page shows it, with no sessions yet, and the secret are put together")
        void machineAndSecret_arePutTogether() {
            // Arrange: a machine just registered, with the token just issued and its user an active member.
            Machine machine = aMachine(aPerson(), "ada-macbook");
            ApiToken token = aToken(machine);
            MachineUsageResponse usage = MachineUsageResponse.builder().state(MachineUsageState.NO_ACCOUNT).build();
            when(apiTokenQueryService.findLive(ApiTokenKind.SKILLS_MACHINE, List.of(machine.getId())))
                    .thenReturn(List.of(token));
            when(skillsUserQueryService.getMemberStatuses(machine.getOrganizationId(),
                    List.of(machine.getUser().getId())))
                    .thenReturn(Map.of(machine.getUser().getId(), OrganizationMemberStatus.ACTIVE));

            // Act: the registration answers.
            MachineCreatedResponse created = machineMapper.toCreatedResponse(machine, usage, "oba_skills_secret");

            // Assert: the secret, and the machine with its token, usage, membership and a session count of zero.
            assertEquals("oba_skills_secret", created.token());
            assertEquals(machine.getId(), created.machine().id());
            assertEquals("ada-macbook", created.machine().machineName());
            assertEquals(token.getId(), created.machine().token().id());
            assertSame(usage, created.machine().usage());
            assertEquals(OrganizationMemberStatus.ACTIVE, created.machine().memberStatus());
            assertEquals(0L, created.machine().sessionCount());
        }
    }

    @Nested
    @DisplayName("Answering a new token with its secret")
    class ToTokenCreatedResponse {

        @Test
        @DisplayName("The secret, the token id, its prefix and its expiry are copied")
        void tokenAndSecret_carryEveryField() {
            // Arrange
            ApiToken token = aToken();

            // Act
            MachineTokenCreatedResponse created = machineMapper.toTokenCreatedResponse(token, "oba_skills_secret");

            // Assert
            assertEquals("oba_skills_secret", created.token());
            assertEquals(token.getId(), created.tokenId());
            assertEquals("oba_skills_ab12", created.tokenPrefix());
            assertEquals(Instant.parse("2027-12-01T08:00:00Z"), created.expiresAt());
        }
    }

    @Nested
    @DisplayName("Showing the machine counts of a user")
    class ToUserSummaryResponse {

        @Test
        @DisplayName("The user, both counts and the last time seen are copied")
        void countedRow_carriesEveryField() {
            // Arrange
            UUID userId = UUID.randomUUID();
            MachineUserSummaryProjection counted = mock(MachineUserSummaryProjection.class);
            when(counted.getUserId()).thenReturn(userId);
            when(counted.getMachines()).thenReturn(3L);
            when(counted.getActiveMachines()).thenReturn(2L);
            when(counted.getLastSeenAt()).thenReturn(UPDATED_AT);

            // Act
            MachineUserSummaryResponse summary = machineMapper.toUserSummaryResponse(counted);

            // Assert
            assertEquals(userId, summary.userId());
            assertEquals(3L, summary.machines());
            assertEquals(2L, summary.activeMachines());
            assertEquals(UPDATED_AT, summary.lastSeenAt());
        }
    }

    @Nested
    @DisplayName("Showing the machine counts of a subscription")
    class ToAccountSummaryResponse {

        @Test
        @DisplayName("The subscription and both counts are copied")
        void countedRow_carriesEveryField() {
            // Arrange
            UUID accountId = UUID.randomUUID();
            MachineAccountSummaryProjection counted = mock(MachineAccountSummaryProjection.class);
            when(counted.getAccountId()).thenReturn(accountId);
            when(counted.getMachines()).thenReturn(5L);
            when(counted.getActiveMachines()).thenReturn(1L);

            // Act
            MachineAccountSummaryResponse summary = machineMapper.toAccountSummaryResponse(counted);

            // Assert
            assertEquals(accountId, summary.accountId());
            assertEquals(5L, summary.machines());
            assertEquals(1L, summary.activeMachines());
        }
    }

    private static User aPerson() {
        User person = User.builder()
                .email("ada@example.com")
                .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build())
                .build();
        person.setId(UUID.randomUUID());
        return person;
    }

    private static Machine aMachine(User owner, String machineName) {
        return aMachine(owner, machineName, UUID.randomUUID());
    }

    private static Machine aMachine(User owner, String machineName, UUID organizationId) {
        Machine machine = Machine.builder()
                .organizationId(organizationId)
                .user(owner)
                .machineName(machineName)
                .build();
        machine.setId(UUID.randomUUID());
        ReflectionTestUtils.setField(machine, "createdAt", CREATED_AT);
        ReflectionTestUtils.setField(machine, "updatedAt", UPDATED_AT);
        return machine;
    }

    private static Account anAccount() {
        Account account = Account.builder()
                .organizationId(UUID.randomUUID())
                .provider(AccountProvider.CLAUDE)
                .accountEmail("ada@example.com")
                .accountOrganizationUuid("org-uuid-1")
                .accountOrganizationName("Korur")
                .billingType("stripe_subscription")
                .organizationType("claude_team")
                .seatTier("team")
                .build();
        account.setId(UUID.randomUUID());
        return account;
    }

    /** A snapshot the machine reported, 12 percent into the five-hour window and 40 into the seven-day one. */
    private static MachineUsageSnapshot aSnapshot(Machine reporter, Instant fiveHourResetsAt,
            Instant sevenDayResetsAt) {
        return MachineUsageSnapshot.builder()
                .machine(reporter)
                .capturedAt(UPDATED_AT)
                .fiveHourUsedPercentage(new BigDecimal("12"))
                .fiveHourResetsAt(fiveHourResetsAt)
                .sevenDayUsedPercentage(new BigDecimal("40"))
                .sevenDayResetsAt(sevenDayResetsAt)
                .build();
    }

    private static ApiToken aToken() {
        return aToken(null);
    }

    private static ApiToken aToken(Machine machine) {
        UUID subjectId = null;
        if (machine != null) {
            subjectId = machine.getId();
        }
        ApiToken token = ApiToken.builder()
                .subjectId(subjectId)
                .tokenPrefix("oba_skills_ab12")
                .lastUsedAt(Instant.parse("2026-12-01T08:40:00Z"))
                .expiresAt(Instant.parse("2027-12-01T08:00:00Z"))
                .build();
        token.setId(UUID.randomUUID());
        ReflectionTestUtils.setField(token, "createdAt", CREATED_AT);
        return token;
    }
}
