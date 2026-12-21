package com.korur.oba.apps.kaya.session.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.support.AbstractSessionIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SessionControllerIT extends AbstractSessionIT {

    private static final String HANDOFF_PATH = "board-export/planning.md";
    private static final String HANDOFF_CONTENT = "# Planning\n\n**Status:** PARTIAL\n";

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    /** One organization with two users on two machines, the way the wall sees a team. */
    private record Team(Tenant tenant, Person ada, Person cy, Machine adaLaptop, Machine cyDesktop) {
    }

    private Team newTeam() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Person cy = signIn(tenant, "cy");
        return new Team(tenant, ada, cy, registerMachine(tenant, ada, "laptop"), registerMachine(tenant, cy, "desktop"));
    }

    /** The team-wide list as the organization's ADMIN, who reads every member's sessions. */
    private MvcResult list(Team team, String query) throws Exception {
        return listAs(team, jwtOf(team.tenant().admin().getUser()), query);
    }

    private MvcResult listAs(Team team, RequestPostProcessor jwt, String query) throws Exception {
        return mockMvc.perform(in(team.tenant(), get("/kaya/sessions" + query), jwt, null))
                .andExpect(status().isOk())
                .andReturn();
    }

    /**
     * Lists the first page of the given size as the organization's ADMIN and counts the SQL statements
     * the listing ran.
     */
    private long countStatementsOfListing(Team team, int amount) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean statisticsWereEnabled = statistics.isStatisticsEnabled();
        try {
            // Statistics are on for the listing only, so the setup statements are not counted.
            statistics.setStatisticsEnabled(true);
            statistics.clear();
            mockMvc.perform(in(team.tenant(), get("/kaya/sessions").param("amount", String.valueOf(amount))
                            .param("page", "1"), jwtOf(team.tenant().admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(amount));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(statisticsWereEnabled);
        }
    }

    private String agentOwnedBy(Team team, Person owner) {
        String agentId = createAgent(team.tenant(), "agent " + uniqueSuffix(), AgentFlow.ROUTINE,
                AgentProvider.ANTHROPIC, "KAZAN", "KAYA");
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                owner.userId(), agentId);
        return agentId;
    }

    private List<String> sessionsOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].sessionId");
    }

    /** The id of the Kaya account ingest learned for the email in the team's organization. */
    private String accountIdOf(Team team, String email) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM kaya.accounts WHERE organization_id = ? AND account_email = ?",
                String.class, team.tenant().organization().getId(), email);
    }

    @Nested
    class ListSessions {

        @Test
        @DisplayName("A tile names its user's kind, the account it ran under and whether it waits for a prompt")
        void session_namesUserKindAccountAndWhetherItWaits() throws Exception {
            // Arrange: Ada's session ran under her Claude account and stopped after a prompt; Cy's is still busy.
            Team team = newTeam();
            String email = "ada.claude@" + team.tenant().domain();
            String waiting = ingestSession(team.adaLaptop(), remote(), 2, batch -> {
                batch.put("events", List.of(event(1, "UserPromptSubmit"), event(2, "Stop")));
                section(batch, "machine").put("account", account(email));
            });
            String busy = ingestSession(team.cyDesktop(), remote(), 1);
            String waitingRow = "$.data[?(@.sessionId=='" + waiting + "')]";
            String busyRow = "$.data[?(@.sessionId=='" + busy + "')]";

            // Act: the session wall is listed.
            String content = list(team, "").getResponse().getContentAsString();

            // Assert: Ada's tile is a person's, names her account and waits; Cy's names no account and does not wait.
            assertEquals(List.of("HUMAN"), JsonPath.read(content, waitingRow + ".userKind"));
            assertEquals(List.of(accountIdOf(team, email)), JsonPath.read(content, waitingRow + ".accountId"));
            assertEquals(List.of(true), JsonPath.read(content, waitingRow + ".waiting"));
            assertNull(JsonPath.<List<String>>read(content, busyRow + ".accountId").get(0));
            assertEquals(List.of(false), JsonPath.read(content, busyRow + ".waiting"));
        }

        @Test
        void sessions_areOrderedByLastEventNewestFirst() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String oldest = ingestSession(team.adaLaptop(), remote, 2);
            String newest = ingestSession(team.adaLaptop(), remote, 9);
            String middle = ingestSession(team.adaLaptop(), remote, 5);

            assertEquals(List.of(newest, middle, oldest), sessionsOf(list(team, "")));
        }

        @Test
        void session_carriesNamesCountsAndLinksOfItsRow() throws Exception {
            Team team = newTeam();
            String session = ingestSession(team.adaLaptop(), remote(), 3, batch -> {
                section(batch, "summary").put("title", "Export the board");
                section(batch, "summary").put("branch", "feature/board-export");
                section(batch, "summary").put("model", "claude-opus-5-5");
                section(batch, "summary").put("ticket", "KAYA-42");
                section(batch, "machine").put("account", account("ada.claude@" + team.tenant().domain()));
            });

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions"), team.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].sessionId").value(session))
                    .andExpect(jsonPath("$.data[0].title").value("Export the board"))
                    .andExpect(jsonPath("$.data[0].branch").value("feature/board-export"))
                    .andExpect(jsonPath("$.data[0].userId").value(team.ada().userId()))
                    .andExpect(jsonPath("$.data[0].userDisplayName").isNotEmpty())
                    .andExpect(jsonPath("$.data[0].machineId").value(team.adaLaptop().machineId()))
                    .andExpect(jsonPath("$.data[0].machineName").value("laptop"))
                    .andExpect(jsonPath("$.data[0].repositoryName").value("scratch"))
                    .andExpect(jsonPath("$.data[0].eventCount").value(3))
                    .andExpect(jsonPath("$.data[0].ended").value(false))
                    .andExpect(jsonPath("$.data[0].accountOrganizationUuid").value(CLAUDE_ORGANIZATION_UUID))
                    .andExpect(jsonPath("$.data[0].links.length()").value(1))
                    .andExpect(jsonPath("$.data[0].links[0].kind").value("KAZAN_TICKET"))
                    .andExpect(jsonPath("$.data[0].links[0].source").value("RECORDER"));
        }

        @Test
        void sessionWithoutLinks_hasAnEmptyLinkList() throws Exception {
            Team team = newTeam();
            ingestSession(team.adaLaptop(), remote(), 1);

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions"), team.ada().jwt(), null))
                    .andExpect(jsonPath("$.data[0].links.length()").value(0));
        }

        @Test
        void emptyOrganization_returnsAnEmptyPage() throws Exception {
            Team team = newTeam();

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions"), team.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0))
                    .andExpect(jsonPath("$.pagination.totalElements").value(0));
        }

        @Test
        void paging_splitsTheSessionsAndReportsTheTotals() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String first = ingestSession(team.adaLaptop(), remote, 5);
            String second = ingestSession(team.adaLaptop(), remote, 4);
            String third = ingestSession(team.adaLaptop(), remote, 3);

            MvcResult pageOne = list(team, "?page=1&amount=2");
            MvcResult pageTwo = list(team, "?page=2&amount=2");

            assertEquals(List.of(first, second), sessionsOf(pageOne));
            assertEquals(List.of(third), sessionsOf(pageTwo));
            assertEquals("3", read(pageOne, "$.pagination.totalElements"));
            assertEquals("2", read(pageOne, "$.pagination.totalPages"));
            assertEquals("2", read(pageTwo, "$.pagination.currentPage"));
        }

        @Test
        void amountOfSixty_isTheDefaultAndTheLimit() throws Exception {
            Team team = newTeam();
            ingestSession(team.adaLaptop(), remote(), 1);

            assertEquals("60", read(list(team, ""), "$.pagination.pageSize"));
            assertEquals("60", read(list(team, "?amount=60"), "$.pagination.pageSize"));
            mockMvc.perform(in(team.tenant(), get("/kaya/sessions?amount=61"), team.ada().jwt(), null))
                    .andExpect(status().isUnprocessableEntity());
            mockMvc.perform(in(team.tenant(), get("/kaya/sessions?amount=0"), team.ada().jwt(), null))
                    .andExpect(status().isUnprocessableEntity());
        }

        @Test
        void searchOverLimit_isRefused() throws Exception {
            Team team = newTeam();

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions").param("search", "x".repeat(201)), team.ada().jwt(), null))
                    .andExpect(status().isUnprocessableEntity());
        }
    }

    @Nested
    @DisplayName("Whose sessions a caller reads")
    class ReaderScope {

        private MvcResult filtersAs(Team team, RequestPostProcessor jwt) throws Exception {
            return mockMvc.perform(in(team.tenant(), get("/kaya/sessions/filters"), jwt, null))
                    .andExpect(status().isOk())
                    .andReturn();
        }

        private void expectNotFound(Team team, Person reader, String path, String session) throws Exception {
            mockMvc.perform(in(team.tenant(), get(path), reader.jwt(), null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAY_NF_001"))
                    .andExpect(jsonPath("$.error.errorValues.sessionId").value(session));
        }

        @Test
        @DisplayName("A member lists only their own sessions and the totals count only those")
        void member_listsOwnSessionsOnly() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String adas = ingestSession(team.adaLaptop(), remote, 1);
            ingestSession(team.cyDesktop(), remote, 1);

            MvcResult result = listAs(team, team.ada().jwt(), "");

            assertEquals(List.of(adas), sessionsOf(result));
            assertEquals("1", read(result, "$.pagination.totalElements"));
        }

        @Test
        @DisplayName("A member who filters by another member's user id gets an empty page")
        void member_userIdOfAnotherMember_returnsAnEmptyPage() throws Exception {
            Team team = newTeam();
            String remote = remote();
            ingestSession(team.adaLaptop(), remote, 1);
            ingestSession(team.cyDesktop(), remote, 1);

            MvcResult result = listAs(team, team.ada().jwt(), "?userId=" + team.cy().userId());

            assertEquals(List.of(), sessionsOf(result));
            assertEquals("0", read(result, "$.pagination.totalElements"));
        }

        @Test
        @DisplayName("A member also lists the sessions of an agent they own, until the agent is handed over")
        void member_listsOwnedAgentSessionsUntilHandedOver() throws Exception {
            Team team = newTeam();
            String agentId = agentOwnedBy(team, team.ada());
            Machine agentMachine = registerMachineForUser(team.tenant(), agentId, "cloud");
            String remote = remote();
            String adas = ingestSession(team.adaLaptop(), remote, 1);
            String agents = ingestSession(agentMachine, remote, 1);
            ingestSession(team.cyDesktop(), remote, 1);

            List<String> whileOwned = sessionsOf(listAs(team, team.ada().jwt(), ""));
            jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                    team.cy().userId(), agentId);
            List<String> afterHandover = sessionsOf(listAs(team, team.ada().jwt(), ""));

            assertEquals(2, whileOwned.size());
            assertEquals(true, whileOwned.containsAll(List.of(adas, agents)));
            assertEquals(List.of(adas), afterHandover);
        }

        @Test
        @DisplayName("A member's filter options name only readable sessions")
        void member_filterOptions_areScopedToReadableSessions() throws Exception {
            Team team = newTeam();
            String remote = remote();
            ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("model", "claude-opus-5-5"));
            ingestSession(team.cyDesktop(), remote, 1, batch -> section(batch, "summary").put("model", "claude-haiku-5"));

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/filters"), team.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.users.length()").value(1))
                    .andExpect(jsonPath("$.data.users[0].id").value(team.ada().userId()))
                    .andExpect(jsonPath("$.data.machines.length()").value(1))
                    .andExpect(jsonPath("$.data.machines[0].machineName").value("laptop"))
                    .andExpect(jsonPath("$.data.models.length()").value(1))
                    .andExpect(jsonPath("$.data.models[0]").value("claude-opus-5-5"));
        }

        @Test
        @DisplayName("An admin and an owner list every member's sessions and see every filter option")
        void adminAndOwner_listEverySession() throws Exception {
            Team team = newTeam();
            String remote = remote();
            ingestSession(team.adaLaptop(), remote, 1);
            ingestSession(team.cyDesktop(), remote, 1);

            for (RequestPostProcessor jwt : new RequestPostProcessor[] {jwtOf(team.tenant().admin().getUser()),
                    jwtOf(team.tenant().owner().getUser())}) {
                assertEquals(2, sessionsOf(listAs(team, jwt, "")).size());
                mockMvc.perform(in(team.tenant(), get("/kaya/sessions/filters"), jwt, null))
                        .andExpect(jsonPath("$.data.users.length()").value(2))
                        .andExpect(jsonPath("$.data.machines.length()").value(2));
            }
        }

        @Test
        @DisplayName("A member opening another member's session, events or handoffs gets 404 KAY_NF_001")
        void member_anotherMembersSession_answers404OnEveryRead() throws Exception {
            Team team = newTeam();
            String cys = ingestSession(team.cyDesktop(), remote(), 2, batch -> withHandoffs(batch,
                    handoff(HANDOFF_PATH, HANDOFF_CONTENT, "2026-10-20T09:10:00Z")));

            expectNotFound(team, team.ada(), "/kaya/sessions/" + cys, cys);
            expectNotFound(team, team.ada(), "/kaya/sessions/" + cys + "/events", cys);
            expectNotFound(team, team.ada(), "/kaya/sessions/" + cys + "/handoffs", cys);
        }

        @Test
        @DisplayName("Another member's session answers the same body as an unknown id")
        void member_anotherMembersSession_answersLikeAnUnknownSession() throws Exception {
            Team team = newTeam();
            String cys = ingestSession(team.cyDesktop(), remote(), 1);

            MvcResult unreadable = mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + cys), team.ada().jwt(), null))
                    .andReturn();
            MvcResult unknown = mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + cys + "x"), team.ada().jwt(), null))
                    .andReturn();

            assertEquals(404, unreadable.getResponse().getStatus());
            assertEquals(read(unknown, "$.error.code"), read(unreadable, "$.error.code"));
        }

        @Test
        @DisplayName("A member reads the detail, events and handoffs of an agent's session when they own the agent")
        void member_ownedAgentSession_isReadable() throws Exception {
            Team team = newTeam();
            String agentId = agentOwnedBy(team, team.ada());
            Machine agentMachine = registerMachineForUser(team.tenant(), agentId, "cloud");
            String session = ingestSession(agentMachine, remote(), 2);

            for (String path : List.of("/kaya/sessions/" + session, "/kaya/sessions/" + session + "/events",
                    "/kaya/sessions/" + session + "/handoffs")) {
                mockMvc.perform(in(team.tenant(), get(path), team.ada().jwt(), null)).andExpect(status().isOk());
            }
            expectNotFound(team, team.cy(), "/kaya/sessions/" + session, session);
        }

        @Test
        @DisplayName("An admin and an owner read another member's session, events and handoffs")
        void adminAndOwner_anotherMembersSession_isReadable() throws Exception {
            Team team = newTeam();
            String cys = ingestSession(team.cyDesktop(), remote(), 2);

            for (RequestPostProcessor jwt : new RequestPostProcessor[] {jwtOf(team.tenant().admin().getUser()),
                    jwtOf(team.tenant().owner().getUser())}) {
                for (String path : List.of("/kaya/sessions/" + cys, "/kaya/sessions/" + cys + "/events",
                        "/kaya/sessions/" + cys + "/handoffs")) {
                    mockMvc.perform(in(team.tenant(), get(path), jwt, null)).andExpect(status().isOk());
                }
            }
        }
    }

    @Nested
    class Filters {

        @Test
        void search_matchesTitleBranchAndTicketKeyIgnoringCase() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String byTitle = ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("title", "Export the Board"));
            String byBranch = ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("branch", "feature/EXPORT-csv"));
            String byTicket = ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("ticket", "KAYA-42"));
            ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("title", "Unrelated"));

            List<String> exports = sessionsOf(list(team, "?search=export"));
            List<String> tickets = sessionsOf(list(team, "?search=kaya-42"));

            assertEquals(2, exports.size());
            assertEquals(true, exports.containsAll(List.of(byTitle, byBranch)));
            assertEquals(List.of(byTicket), tickets);
            assertEquals(List.of(), sessionsOf(list(team, "?search=nothing-like-it")));
        }

        @Test
        void searchWithLikeWildcards_matchesThemLiterally() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String percent = ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("title", "Reach 100% coverage"));
            ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("title", "Reach 100 percent"));

            MvcResult result = mockMvc.perform(in(team.tenant(), get("/kaya/sessions").param("search", "100%"), team.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andReturn();

            assertEquals(List.of(percent), sessionsOf(result));
        }

        @Test
        void repositoryId_returnsOnlyThatRepositorysSessions() throws Exception {
            Team team = newTeam();
            String inFirst = ingestSession(team.adaLaptop(), remote(), 1);
            ingestSession(team.adaLaptop(), remote(), 1);
            String repositoryId = jdbcTemplate.queryForObject(
                    "SELECT repository_id::text FROM kaya.sessions WHERE session_id = ?", String.class, inFirst);

            assertEquals(List.of(inFirst), sessionsOf(list(team, "?repositoryId=" + repositoryId)));
        }

        @Test
        void userId_returnsOnlyThatUsersSessions() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String adas = ingestSession(team.adaLaptop(), remote, 1);
            String cys = ingestSession(team.cyDesktop(), remote, 1);

            assertEquals(List.of(adas), sessionsOf(list(team, "?userId=" + team.ada().userId())));
            assertEquals(List.of(cys), sessionsOf(list(team, "?userId=" + team.cy().userId())));
        }

        @Test
        void machineId_returnsOnlyThatMachinesSessions() throws Exception {
            Team team = newTeam();
            String remote = remote();
            ingestSession(team.adaLaptop(), remote, 1);
            String cys = ingestSession(team.cyDesktop(), remote, 1);

            assertEquals(List.of(cys), sessionsOf(list(team, "?machineId=" + team.cyDesktop().machineId())));
        }

        @Test
        void model_returnsOnlySessionsOnThatModel() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String opus = ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("model", "claude-opus-5-5"));
            ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("model", "claude-haiku-5"));

            assertEquals(List.of(opus), sessionsOf(list(team, "?model=claude-opus-5-5")));
        }

        @Test
        void accountOrganizationUuid_returnsOnlySessionsOfThatSubscription() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String withAccount = ingestSession(team.adaLaptop(), remote, 1,
                    batch -> section(batch, "machine").put("account", account("ada.claude@" + team.tenant().domain())));
            ingestSession(team.cyDesktop(), remote, 1);

            assertEquals(List.of(withAccount), sessionsOf(list(team, "?accountOrganizationUuid=" + CLAUDE_ORGANIZATION_UUID)));
        }

        @Test
        @DisplayName("Filtering by account keeps the sessions that ran under it; an unknown account matches none")
        void accountId_returnsOnlySessionsOfThatAccount() throws Exception {
            // Arrange: Ada's session ran under her account, Cy's under his, and one of Cy's under none.
            Team team = newTeam();
            String remote = remote();
            String adaEmail = "ada.claude@" + team.tenant().domain();
            String withAccount = ingestSession(team.adaLaptop(), remote, 1,
                    batch -> section(batch, "machine").put("account", account(adaEmail)));
            ingestSession(team.cyDesktop(), remote, 1,
                    batch -> section(batch, "machine").put("account", account("cy.claude@" + team.tenant().domain())));
            ingestSession(team.cyDesktop(), remote, 1);

            // Act: the wall is filtered by Ada's account and by an account nobody has.
            List<String> sessionsUnderAdasAccount = sessionsOf(list(team, "?accountId=" + accountIdOf(team, adaEmail)));
            List<String> sessionsUnderAnUnknownAccount = sessionsOf(list(team, "?accountId=" + UUID.randomUUID()));

            // Assert: only Ada's session ran under her account, and the unknown account matches none.
            assertEquals(List.of(withAccount), sessionsUnderAdasAccount);
            assertEquals(List.of(), sessionsUnderAnUnknownAccount);
        }

        @Test
        void ended_splitsFinishedFromRunningSessions() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String finished = ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("ended", true));
            String running = ingestSession(team.adaLaptop(), remote, 1);

            assertEquals(List.of(finished), sessionsOf(list(team, "?ended=true")));
            assertEquals(List.of(running), sessionsOf(list(team, "?ended=false")));
            assertEquals(2, sessionsOf(list(team, "")).size());
        }

        @Test
        void combinedFilters_applyTogether() throws Exception {
            Team team = newTeam();
            String remote = remote();
            String match = ingestSession(team.adaLaptop(), remote, 1, batch -> {
                section(batch, "summary").put("model", "claude-opus-5-5");
                section(batch, "summary").put("title", "Export");
            });
            ingestSession(team.cyDesktop(), remote, 1, batch -> {
                section(batch, "summary").put("model", "claude-opus-5-5");
                section(batch, "summary").put("title", "Export");
            });
            ingestSession(team.adaLaptop(), remote, 1, batch -> section(batch, "summary").put("model", "claude-haiku-5"));

            assertEquals(List.of(match), sessionsOf(list(team,
                    "?search=export&model=claude-opus-5-5&userId=" + team.ada().userId())));
        }

        @Test
        void filterOptions_listOnlyValuesTheOrganizationsSessionsHold() throws Exception {
            Team team = newTeam();
            Team other = newTeam();
            String remote = remote();
            ingestSession(team.adaLaptop(), remote, 1, batch -> {
                section(batch, "summary").put("model", "claude-opus-5-5");
                section(batch, "machine").put("account", account("ada.claude@" + team.tenant().domain()));
            });
            ingestSession(other.adaLaptop(), remote(), 1, batch -> section(batch, "summary").put("model", "claude-other-9"));

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/filters"), team.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.users.length()").value(1))
                    .andExpect(jsonPath("$.data.users[0].id").value(team.ada().userId()))
                    .andExpect(jsonPath("$.data.machines.length()").value(1))
                    .andExpect(jsonPath("$.data.machines[0].machineName").value("laptop"))
                    .andExpect(jsonPath("$.data.machines[0].userId").value(team.ada().userId()))
                    .andExpect(jsonPath("$.data.models.length()").value(1))
                    .andExpect(jsonPath("$.data.models[0]").value("claude-opus-5-5"))
                    .andExpect(jsonPath("$.data.subscriptions.length()").value(1))
                    .andExpect(jsonPath("$.data.subscriptions[0].uuid").value(CLAUDE_ORGANIZATION_UUID));
        }

        @Test
        void filterOptions_ofAnEmptyOrganization_areEmpty() throws Exception {
            Team team = newTeam();

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/filters"), team.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.users.length()").value(0))
                    .andExpect(jsonPath("$.data.models.length()").value(0));
        }
    }

    @Nested
    class Detail {

        @Test
        @DisplayName("The detail names the user's kind and the account the session ran under")
        void session_namesUserKindAndAccount() throws Exception {
            // Arrange: Ada's session ran under her Claude account.
            Team team = newTeam();
            String email = "ada.claude@" + team.tenant().domain();
            String session = ingestSession(team.adaLaptop(), remote(), 1,
                    batch -> section(batch, "machine").put("account", account(email)));

            // Act: Ada opens the session's detail.
            ResultActions detail = mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session),
                    team.ada().jwt(), null));

            // Assert: the detail is a person's and names her account.
            detail.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.userKind").value("HUMAN"))
                    .andExpect(jsonPath("$.data.accountId").value(accountIdOf(team, email)));
        }

        @Test
        void session_returnsTheSummaryStagesSubagentsAndHandoffs() throws Exception {
            Team team = newTeam();
            String session = ingestSession(team.adaLaptop(), remote(), 4, batch -> {
                section(batch, "summary").put("title", "Export the board");
                section(batch, "summary").put("session_title", "Exporting");
                section(batch, "summary").put("first_prompt", "Export the board as CSV");
                section(batch, "summary").put("cwd", "/work/repo");
                withHandoffs(batch, handoff(HANDOFF_PATH, HANDOFF_CONTENT, "2026-10-20T09:10:00Z"));
            });

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session), team.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionId").value(session))
                    .andExpect(jsonPath("$.data.title").value("Export the board"))
                    .andExpect(jsonPath("$.data.sessionTitle").value("Exporting"))
                    .andExpect(jsonPath("$.data.firstPrompt").value("Export the board as CSV"))
                    .andExpect(jsonPath("$.data.cwd").value("/work/repo"))
                    .andExpect(jsonPath("$.data.eventCount").value(4))
                    .andExpect(jsonPath("$.data.machineName").value("laptop"))
                    .andExpect(jsonPath("$.data.stages").doesNotExist())
                    .andExpect(jsonPath("$.data.subagents").isArray())
                    .andExpect(jsonPath("$.data.skillUses").isArray())
                    .andExpect(jsonPath("$.data.handoffs.length()").value(1))
                    .andExpect(jsonPath("$.data.handoffs[0].path").value(HANDOFF_PATH))
                    .andExpect(jsonPath("$.data.handoffs[0].status").value("PARTIAL"))
                    .andExpect(jsonPath("$.data.handoffs[0].content").doesNotExist());
        }

        @Test
        void unknownSession_answers404() throws Exception {
            Team team = newTeam();

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/no-such-session"), team.ada().jwt(), null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAY_NF_001"))
                    .andExpect(jsonPath("$.error.errorValues.sessionId").value("no-such-session"));
        }

        @Test
        void sessionIdWithForbiddenCharacters_answers422() throws Exception {
            Team team = newTeam();

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/bad.session"), team.ada().jwt(), null))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
    }

    @Nested
    class EventsAndHandoffs {

        @Test
        void events_comeInSeqOrderWithTheRecordedFields() throws Exception {
            Team team = newTeam();
            String session = ingestSession(team.adaLaptop(), remote(), 3);

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session + "/events"), team.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(3))
                    .andExpect(jsonPath("$.data[0].seq").value(1))
                    .andExpect(jsonPath("$.data[2].seq").value(3))
                    .andExpect(jsonPath("$.data[0].event").value("UserPromptSubmit"))
                    .andExpect(jsonPath("$.data[0].at").value(BASE_TIME.plusSeconds(1).toString()));
        }

        @Test
        void events_afterSeq_returnOnlyLaterEvents() throws Exception {
            Team team = newTeam();
            String session = ingestSession(team.adaLaptop(), remote(), 5);

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session + "/events?afterSeq=3"), team.ada().jwt(), null))
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].seq").value(4));
            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session + "/events?afterSeq=5"), team.ada().jwt(), null))
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void events_keepThePayloadFieldsOfTheRecorder() throws Exception {
            Team team = newTeam();
            String session = sessionId();
            Map<String, Object> bash = event(1, "PreToolUse");
            bash.put("tool_name", "Bash");
            bash.put("command", "git status");
            send(team.adaLaptop().token(), batch(team.adaLaptop(), session, remote(), List.of(bash))).andExpect(status().isOk());

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session + "/events"), team.ada().jwt(), null))
                    .andExpect(jsonPath("$.data[0].tool_name").value("Bash"))
                    .andExpect(jsonPath("$.data[0].command").value("git status"));
        }

        @Test
        void events_negativeAfterSeq_answers422() throws Exception {
            Team team = newTeam();
            String session = ingestSession(team.adaLaptop(), remote(), 1);

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session + "/events?afterSeq=-1"), team.ada().jwt(), null))
                    .andExpect(status().isUnprocessableEntity());
        }

        @Test
        void handoffs_returnContentAndStatusByPath() throws Exception {
            Team team = newTeam();
            String session = ingestSession(team.adaLaptop(), remote(), 1, batch -> withHandoffs(batch,
                    handoff("c-feature/review.md", "# R\n\n**Status:** DONE\n", "2026-10-20T09:20:00Z"),
                    handoff(HANDOFF_PATH, HANDOFF_CONTENT, "2026-10-20T09:10:00Z")));

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session + "/handoffs"), team.ada().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].path").value(HANDOFF_PATH))
                    .andExpect(jsonPath("$.data[0].content").value(HANDOFF_CONTENT))
                    .andExpect(jsonPath("$.data[0].status").value("PARTIAL"))
                    .andExpect(jsonPath("$.data[1].path").value("c-feature/review.md"))
                    .andExpect(jsonPath("$.data[1].status").value("DONE"));
        }

        @Test
        void handoffs_ofASessionWithNone_areEmpty() throws Exception {
            Team team = newTeam();
            String session = ingestSession(team.adaLaptop(), remote(), 1);

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session + "/handoffs"), team.ada().jwt(), null))
                    .andExpect(jsonPath("$.data.length()").value(0));
        }
    }

    @Nested
    @DisplayName("Reading the events of a session")
    class GetEvents {

        @Test
        @DisplayName("A call auto mode refused comes back with the refused tool and the reason it gave")
        void permissionDenied_keepsTheToolAndTheReason() throws Exception {
            // Arrange
            // A member's session reports that auto mode refused a Bash call, with the reason it gave.
            Team team = newTeam();
            String session = sessionId();
            Map<String, Object> denied = event(1, "PermissionDenied");
            denied.put("tool_name", "Bash");
            denied.put("tool_use_id", "toolu_01");
            denied.put("reason", "Pushing to the default branch is not allowed");
            // The member's machine sends the event to Kaya.
            send(team.adaLaptop().token(), batch(team.adaLaptop(), session, remote(), List.of(denied)))
                    .andExpect(status().isOk());

            // Act: the member opens the session's events.
            ResultActions events = mockMvc.perform(in(team.tenant(), get("/kaya/sessions/" + session + "/events"),
                    team.ada().jwt(), null));

            // Assert: the events show the refusal with its tool and its reason.
            events.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].event").value("PermissionDenied"))
                    .andExpect(jsonPath("$.data[0].tool_name").value("Bash"))
                    .andExpect(jsonPath("$.data[0].reason").value("Pushing to the default branch is not allowed"));
        }
    }

    @Nested
    class TenantIsolation {

        @Test
        void sessionOfAnotherOrganization_answers404OnEveryRead() throws Exception {
            Team team = newTeam();
            Team other = newTeam();
            String session = ingestSession(team.adaLaptop(), remote(), 2);

            for (String path : List.of("/kaya/sessions/" + session, "/kaya/sessions/" + session + "/events", "/kaya/sessions/" + session + "/handoffs")) {
                mockMvc.perform(in(other.tenant(), get(path), other.ada().jwt(), null))
                        .andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.error.code").value("KAY_NF_001"))
                        .andExpect(jsonPath("$.error.errorValues.sessionId").value(session));
            }
        }

        @Test
        void list_neverShowsAnotherOrganizationsSessions() throws Exception {
            Team team = newTeam();
            Team other = newTeam();
            ingestSession(team.adaLaptop(), remote(), 2);
            String others = ingestSession(other.adaLaptop(), remote(), 2);

            assertEquals(List.of(others), sessionsOf(list(other, "")));
            assertEquals(1, sessionsOf(list(team, "")).size());
        }

        @Test
        void filterById_ofAnotherOrganization_matchesNothing() throws Exception {
            Team team = newTeam();
            Team other = newTeam();
            ingestSession(team.adaLaptop(), remote(), 1);

            assertEquals(List.of(), sessionsOf(list(other, "?userId=" + team.ada().userId())));
            assertEquals(List.of(), sessionsOf(list(other, "?machineId=" + team.adaLaptop().machineId())));
        }

        @Test
        void memberOfAnotherOrganization_isRefusedWithThisOrganizationsHeader() throws Exception {
            Team team = newTeam();
            Team other = newTeam();

            mockMvc.perform(in(team.tenant(), get("/kaya/sessions"), other.ada().jwt(), null))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    class Authentication {

        @Test
        void requestWithoutJwt_answers401() throws Exception {
            Team team = newTeam();

            mockMvc.perform(get("/kaya/sessions").header("X-Organization-ID", team.tenant().id()))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void requestWithMachineToken_answers401() throws Exception {
            Team team = newTeam();

            mockMvc.perform(get("/kaya/sessions")
                            .header("X-Organization-ID", team.tenant().id())
                            .header("Authorization", "Bearer " + team.adaLaptop().token()))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void requestWithoutOrganizationHeader_isRefused() throws Exception {
            Team team = newTeam();

            mockMvc.perform(get("/kaya/sessions").with(team.ada().jwt()))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    class RemovedPath {

        @Test
        void formerChatsPath_answers404() throws Exception {
            Team team = newTeam();

            mockMvc.perform(in(team.tenant(), get("/kaya/chats"), team.ada().jwt(), null))
                    .andExpect(status().isNotFound());
        }

        @Test
        void formerChatsDetailPath_answers404() throws Exception {
            Team team = newTeam();
            String session = ingestSession(team.adaLaptop(), remote(), 2);

            mockMvc.perform(in(team.tenant(), get("/kaya/chats/" + session), team.ada().jwt(), null))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    class ListingStatements {

        /**
         * A tile names its repository, user, machine, account, links and whether it waits, so these are
         * read for the whole page at once, never one session at a time.
         */
        @Test
        @DisplayName("A page of 2 and a page of 5 sessions on two machines run the same number of statements")
        void pageOfTwoAndPageOfFive_runTheSameNumberOfStatements() throws Exception {
            // Arrange: five sessions alternating between Ada's laptop and Cy's desktop.
            Team team = newTeam();
            String remote = remote();
            for (int index = 0; index < 5; index++) {
                Machine machine = team.cyDesktop();
                if (index % 2 == 0) {
                    machine = team.adaLaptop();
                }
                ingestSession(machine, remote, index + 1);
            }
            // The first call warms the plan caches and the connection pool, as a running server has.
            countStatementsOfListing(team, 2);

            // Act
            long statementsForTwo = countStatementsOfListing(team, 2);
            long statementsForFive = countStatementsOfListing(team, 5);

            // Assert
            assertEquals(statementsForTwo, statementsForFive, "statements for 5 vs 2 sessions");
        }
    }
}
