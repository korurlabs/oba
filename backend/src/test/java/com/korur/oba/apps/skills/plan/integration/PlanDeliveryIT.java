package com.korur.oba.apps.skills.plan.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.support.AbstractIngestIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.hamcrest.Matchers.endsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlanDeliveryIT extends AbstractIngestIT {

    private static final String PENDING = "/skills/delivery/plan-feedback";
    private static final String ACKS = "/skills/delivery/plan-feedback/acks";
    private static final String SESSION_PLANS = "/skills/delivery/plans";
    private static final String SPEC_PATH = "docs/private/plans/skills/04_SKILLS_PLANS.md";
    private static final String SPEC_CONTENT = "# Skills plans\n\n## 1. Summary\n\nPlans are reviewed in Skills.\n";
    private static final String BRANCH = "feature/plans";

    /** One organization with a spec written by Ada's session on a branch, and a comment of Bo on it. */
    private record Fixture(Tenant tenant, Machine ada, Person bo, String session, String remote, String planId,
            String feedbackId) {
    }

    private Fixture newFixture() throws Exception {
        Fixture open = newOpenFixture();
        MvcResult given = mockMvc.perform(in(open.tenant(), post("/skills/plans/" + open.planId() + "/feedback"),
                        open.bo().jwt(),
                        "{\"versionNumber\":1,\"decision\":\"REQUEST_CHANGES\",\"comment\":\"Split step 3\","
                                + "\"lineStart\":3,\"lineEnd\":4}"))
                .andExpect(status().isCreated())
                .andReturn();
        return new Fixture(open.tenant(), open.ada(), open.bo(), open.session(), open.remote(), open.planId(),
                read(given, "$.data.id"));
    }

    /** One organization with a spec written by Ada's session on a branch, which nobody has decided yet. */
    private Fixture newOpenFixture() throws Exception {
        Tenant tenant = newTenant();
        Machine ada = registerMachine(tenant, signIn(tenant, "ada"), "laptop");
        Person bo = signIn(tenant, "bo");
        String session = sessionId();
        String remote = remote();
        Map<String, Object> batch = batch(ada, session, remote, events(1, 1));
        section(batch, "summary").put("branch", BRANCH);
        batch.put("plans", List.of(spec()));
        send(ada.token(), batch).andExpect(status().isOk());
        return new Fixture(tenant, ada, bo, session, remote, specWrittenIn(session), null);
    }

    /** The id of the spec in the repository of the given session. */
    private String specWrittenIn(String session) {
        return jdbcTemplate.queryForObject("""
                SELECT p.id::text FROM skills.plans p JOIN skills.sessions s ON s.repository_id = p.repository_id
                WHERE s.session_id = ? AND p.path = ?
                """, String.class, session, SPEC_PATH);
    }

    private static Map<String, Object> spec() {
        return spec(SPEC_CONTENT);
    }

    private static Map<String, Object> spec(String content) {
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("kind", "SPEC");
        plan.put("source", "FILE");
        plan.put("path", SPEC_PATH);
        plan.put("content", content);
        plan.put("capturedAt", "2026-10-25T09:00:00Z");
        return plan;
    }

    /** The given session of Ada writes version 2 of the fixture's spec, with one more line. */
    private void writeSecondVersion(Fixture fixture, String session, long seq) throws Exception {
        Map<String, Object> batch = batch(fixture.ada(), session, fixture.remote(), events(seq, seq));
        section(batch, "summary").put("branch", BRANCH);
        batch.put("plans", List.of(spec(SPEC_CONTENT + "\nStep 4 checks the session.\n")));
        send(fixture.ada().token(), batch).andExpect(status().isOk());
    }

    private ResultActions approve(String token, String planId, String sessionId, Integer versionNumber)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", sessionId);
        body.put("versionNumber", versionNumber);
        return machine(token, post(SESSION_PLANS + "/" + planId + "/approval").contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    private String reviewState(String planId) {
        return jdbcTemplate.queryForObject("SELECT review_state::text FROM skills.plans WHERE id = ?::uuid",
                String.class, planId);
    }

    private List<Map<String, Object>> feedbackRows(String planId) {
        return jdbcTemplate.queryForList("""
                SELECT f.decision::text AS decision, f.reviewer_id, f.comment, f.delivered_at, f.delivered_session_id,
                       v.number AS version_number
                FROM skills.plan_feedback f JOIN skills.plan_versions v ON v.id = f.version_id
                WHERE f.plan_id = ?::uuid
                """, planId);
    }

    /**
     * An undecided {@link com.korur.oba.apps.skills.plan.enums.PlanKind#AGENT} plan of a ticket in the fixture's
     * repository whose latest session is the fixture's session. The service never links an agent's plan to a session,
     * so the row is written here to show that the end of a session still leaves such a plan open.
     */
    private String insertAgentPlanOfTheSession(Fixture fixture) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO skills.plans (organization_id, repository_id, kind, ticket_id, title, user_id,
                                        latest_version_number, latest_session_id, last_changed_at)
                SELECT p.organization_id, p.repository_id, 'AGENT'::plan_plan_kind_enum, gen_random_uuid(),
                       'Export the board', p.user_id, 1, p.latest_session_id, now()
                FROM skills.plans p
                WHERE p.id = ?::uuid
                RETURNING id::text
                """, String.class, fixture.planId());
    }

    /** Ada's session reports that it has ended on the branch. */
    private void endSession(Fixture fixture) throws Exception {
        Map<String, Object> batch = batch(fixture.ada(), fixture.session(), fixture.remote(), events(2, 2));
        section(batch, "summary").put("branch", BRANCH);
        section(batch, "summary").put("ended", true);
        send(fixture.ada().token(), batch).andExpect(status().isOk());
    }

    private ResultActions machine(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions ack(String token, String sessionId, String... feedbackIds) throws Exception {
        return machine(token, post(ACKS).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("sessionId", sessionId, "feedbackIds", List.of(feedbackIds)))));
    }

    /**
     * Adds feedback of an agent on version 1 of the fixture's plan, written before Bo's, so it would be
     * served first if agents' feedback were served. Returns the id of the newest row.
     */
    private String insertAgentFeedback(Fixture fixture, int rows) {
        UUID agentId = insertAgent(fixture.tenant(), "reviewer " + uniqueSuffix()).getId();
        List<String> ids = jdbcTemplate.queryForList("""
                INSERT INTO skills.plan_feedback (plan_id, version_id, reviewer_id, decision, comment, created_at)
                SELECT p.id, v.id, ?, 'REQUEST_CHANGES'::plan_plan_feedback_decision_enum, 'Run the cleanup now',
                       now() - make_interval(hours => g)
                FROM skills.plans p JOIN skills.plan_versions v ON v.plan_id = p.id AND v.number = 1,
                     generate_series(1, ?) g
                WHERE p.id = ?::uuid
                RETURNING id::text
                """, String.class, agentId, rows, fixture.planId());
        assertEquals(rows, ids.size());
        return ids.getFirst();
    }

    private int openFeedbackCount(String planId) {
        Integer count = jdbcTemplate.queryForObject("SELECT open_feedback_count FROM skills.plans WHERE id = ?::uuid",
                Integer.class, planId);
        assertNotNull(count);
        return count;
    }

    @Nested
    class PendingBySessions {

        @Test
        void getPending_sessionOfTheTokensUser_returnsTheFeedback() throws Exception {
            Fixture fixture = newFixture();

            machine(fixture.ada().token(), get(PENDING).param("sessionId", fixture.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(fixture.feedbackId()))
                    .andExpect(jsonPath("$.data[0].planId").value(fixture.planId()))
                    .andExpect(jsonPath("$.data[0].planUrl").value(endsWith("/plans/" + fixture.planId())))
                    .andExpect(jsonPath("$.data[0].kind").value("SPEC"))
                    .andExpect(jsonPath("$.data[0].path").value(SPEC_PATH))
                    .andExpect(jsonPath("$.data[0].versionNumber").value(1))
                    .andExpect(jsonPath("$.data[0].latestVersionNumber").value(1))
                    .andExpect(jsonPath("$.data[0].sessionId").value(fixture.session()))
                    .andExpect(jsonPath("$.data[0].reviewerName").isNotEmpty())
                    .andExpect(jsonPath("$.data[0].decision").value("REQUEST_CHANGES"))
                    .andExpect(jsonPath("$.data[0].comment").value("Split step 3"))
                    .andExpect(jsonPath("$.data[0].lineStart").value(3))
                    .andExpect(jsonPath("$.data[0].lineEnd").value(4));
        }

        @Test
        void getPending_unknownSession_returnsEmpty() throws Exception {
            Fixture fixture = newFixture();

            machine(fixture.ada().token(), get(PENDING).param("sessionId", sessionId()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void getPending_tokenOfAnotherUser_returnsEmpty() throws Exception {
            Fixture fixture = newFixture();
            Machine boLaptop = registerMachine(fixture.tenant(), fixture.bo(), "bo-laptop");

            machine(boLaptop.token(), get(PENDING).param("sessionId", fixture.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void getPending_tokenOfAnotherOrganization_returnsEmpty() throws Exception {
            Fixture fixture = newFixture();
            Tenant other = newTenant();
            Machine stranger = registerMachine(other, signIn(other, "eve"), "eve-laptop");

            machine(stranger.token(), get(PENDING).param("sessionId", fixture.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void getPending_feedbackOfAnAgent_servesOnlyThePersonsFeedback() throws Exception {
            Fixture fixture = newFixture();
            insertAgentFeedback(fixture, 1);

            machine(fixture.ada().token(), get(PENDING).param("sessionId", fixture.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(fixture.feedbackId()))
                    .andExpect(jsonPath("$.data[0].comment").value("Split step 3"));
        }

        @Test
        void getPending_morePendingAgentFeedbackThanAPage_stillServesThePersonsFeedback() throws Exception {
            Fixture fixture = newFixture();
            insertAgentFeedback(fixture, 50);

            machine(fixture.ada().token(), get(PENDING).param("sessionId", fixture.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(fixture.feedbackId()));
        }

        @Test
        void getPending_feedbackOfAnAgent_isNotServedEvenAfterThePersonsIsAcknowledged() throws Exception {
            Fixture fixture = newFixture();
            String agentFeedbackId = insertAgentFeedback(fixture, 1);
            ack(fixture.ada().token(), fixture.session(), fixture.feedbackId()).andExpect(status().isOk());

            machine(fixture.ada().token(), get(PENDING).param("sessionId", fixture.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
            assertEquals(0L, count("SELECT count(*) FROM skills.plan_feedback WHERE id = ?::uuid "
                    + "AND delivered_at IS NOT NULL", agentFeedbackId));
        }

        @Test
        void getPending_feedbackOfADeletedReviewer_isNotServed() throws Exception {
            Fixture fixture = newFixture();
            jdbcTemplate.update("UPDATE shrine.users SET deleted = true WHERE id = ?", fixture.bo().user().getId());

            machine(fixture.ada().token(), get(PENDING).param("sessionId", fixture.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void getPending_moreThanTwentySessions_returns422() throws Exception {
            Fixture fixture = newFixture();
            MockHttpServletRequestBuilder request = get(PENDING);
            for (int i = 0; i < 21; i++) {
                request.param("sessionId", sessionId());
            }

            machine(fixture.ada().token(), request)
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
    }

    @Nested
    class PendingByBranch {

        @Test
        void getPending_latestSessionLive_returnsEmpty() throws Exception {
            Fixture fixture = newFixture();

            machine(fixture.ada().token(), get(PENDING).param("remoteUrl", fixture.remote()).param("branch", BRANCH))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void getPending_latestSessionEndedOnTheBranch_returnsTheFeedback() throws Exception {
            Fixture fixture = newFixture();
            endSession(fixture);

            machine(fixture.ada().token(), get(PENDING).param("remoteUrl", fixture.remote()).param("branch", BRANCH))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(fixture.feedbackId()))
                    .andExpect(jsonPath("$.data[0].sessionId").value(fixture.session()));
        }

        @Test
        void getPending_otherBranchOrUser_returnsEmpty() throws Exception {
            Fixture fixture = newFixture();
            endSession(fixture);
            Machine boLaptop = registerMachine(fixture.tenant(), fixture.bo(), "bo-laptop");

            machine(fixture.ada().token(), get(PENDING).param("remoteUrl", fixture.remote()).param("branch", "main"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
            machine(boLaptop.token(), get(PENDING).param("remoteUrl", fixture.remote()).param("branch", BRANCH))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void getPending_unknownRemote_returnsEmpty() throws Exception {
            Fixture fixture = newFixture();
            endSession(fixture);

            machine(fixture.ada().token(), get(PENDING).param("remoteUrl", remote()).param("branch", BRANCH))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void getPending_tokenOfAnotherOrganization_returnsEmpty() throws Exception {
            Fixture fixture = newFixture();
            endSession(fixture);
            Tenant other = newTenant();
            Machine stranger = registerMachine(other, signIn(other, "eve"), "eve-laptop");

            machine(stranger.token(), get(PENDING).param("remoteUrl", fixture.remote()).param("branch", BRANCH))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        void getPending_neitherOrBothForms_returns400() throws Exception {
            Fixture fixture = newFixture();

            machine(fixture.ada().token(), get(PENDING))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("SKL_PLN_004"));
            machine(fixture.ada().token(), get(PENDING).param("sessionId", fixture.session())
                            .param("remoteUrl", fixture.remote()).param("branch", BRANCH))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("SKL_PLN_004"));
            machine(fixture.ada().token(), get(PENDING).param("remoteUrl", fixture.remote()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("SKL_PLN_004"));
        }
    }

    @Nested
    class Acknowledge {

        @Test
        void acknowledge_twice_marksOnceAndLowersTheCountOnce() throws Exception {
            Fixture fixture = newFixture();
            String receiver = sessionId();
            assertEquals(1, openFeedbackCount(fixture.planId()));

            ack(fixture.ada().token(), receiver, fixture.feedbackId())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionId").value(receiver))
                    .andExpect(jsonPath("$.data.acknowledged").value(1));
            ack(fixture.ada().token(), receiver, fixture.feedbackId())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.acknowledged").value(0));

            assertEquals(0, openFeedbackCount(fixture.planId()));
            machine(fixture.ada().token(), get(PENDING).param("sessionId", fixture.session()))
                    .andExpect(jsonPath("$.data.length()").value(0));
            mockMvc.perform(in(fixture.tenant(), get("/skills/plans/" + fixture.planId()), fixture.ada().owner().jwt(), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.feedback[0].deliveredSessionId").value(receiver))
                    .andExpect(jsonPath("$.data.feedback[0].deliveredAt").isNotEmpty())
                    .andExpect(jsonPath("$.data.openFeedbackCount").value(0));
        }

        @Test
        void acknowledge_tokenOfAnotherUserOrOrganization_marksNothing() throws Exception {
            Fixture fixture = newFixture();
            Machine boLaptop = registerMachine(fixture.tenant(), fixture.bo(), "bo-laptop");
            Tenant other = newTenant();
            Machine stranger = registerMachine(other, signIn(other, "eve"), "eve-laptop");

            ack(boLaptop.token(), sessionId(), fixture.feedbackId())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.acknowledged").value(0));
            ack(stranger.token(), sessionId(), fixture.feedbackId())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.acknowledged").value(0));

            assertEquals(1, openFeedbackCount(fixture.planId()));
        }

        @Test
        void acknowledge_unknownId_marksNothing() throws Exception {
            Fixture fixture = newFixture();

            ack(fixture.ada().token(), sessionId(), UUID.randomUUID().toString())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.acknowledged").value(0));

            assertEquals(1, openFeedbackCount(fixture.planId()));
        }

        @Test
        void acknowledge_noFeedbackIds_returns422() throws Exception {
            Fixture fixture = newFixture();

            ack(fixture.ada().token(), sessionId())
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        @Test
        void acknowledge_withoutToken_returns401() throws Exception {
            mockMvc.perform(post(ACKS).contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("sessionId", sessionId(), "feedbackIds", List.of(UUID.randomUUID().toString())))))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("Reading the plans a session's terminal waits on")
    class GetSessionPlans {

        @Test
        @DisplayName("The session's open plan comes with its page, its latest version and its state")
        void openPlanOfTheSession_comesWithItsPageVersionAndState() throws Exception {
            // Arrange
            // Ada's session wrote a spec nobody has decided.
            Fixture fixture = newOpenFixture();

            // Act: the session's terminal asks for its plans.
            ResultActions sessionPlans = machine(fixture.ada().token(),
                    get(SESSION_PLANS).param("sessionId", fixture.session()));

            // Assert: the session gets the spec, waiting for its verdict.
            sessionPlans.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].planId").value(fixture.planId()))
                    .andExpect(jsonPath("$.data[0].kind").value("SPEC"))
                    .andExpect(jsonPath("$.data[0].planUrl").value(endsWith("/plans/" + fixture.planId())))
                    .andExpect(jsonPath("$.data[0].latestVersionNumber").value(1))
                    .andExpect(jsonPath("$.data[0].reviewState").value("OPEN"));
        }

        @Test
        @DisplayName("A plan a reviewer decided shows the verdict to the session")
        void decidedPlan_showsItsVerdict() throws Exception {
            // Arrange
            // Bo sent Ada's spec back for changes.
            Fixture fixture = newFixture();

            // Act: the session's terminal asks for its plans.
            ResultActions sessionPlans = machine(fixture.ada().token(),
                    get(SESSION_PLANS).param("sessionId", fixture.session()));

            // Assert: the session sees the verdict.
            sessionPlans.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].reviewState").value("CHANGES_REQUESTED"));
        }

        @Test
        @DisplayName("A plan closed when its session ended shows the session that it is closed")
        void closedPlan_showsThatItIsClosed() throws Exception {
            // Arrange
            // Ada's session wrote a spec, and ended before anyone decided it.
            Fixture fixture = newOpenFixture();
            endSession(fixture);

            // Act: the session's terminal asks for its plans.
            ResultActions sessionPlans = machine(fixture.ada().token(),
                    get(SESSION_PLANS).param("sessionId", fixture.session()));

            // Assert: the session sees the spec closed.
            sessionPlans.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].reviewState").value("CLOSED"));
        }

        @Test
        @DisplayName("A session Skills has not received has no plans")
        void unknownSession_hasNoPlans() throws Exception {
            // Arrange
            // Ada's session wrote a spec.
            Fixture fixture = newOpenFixture();

            // Act: Ada's machine asks for a session Skills never received.
            ResultActions sessionPlans = machine(fixture.ada().token(), get(SESSION_PLANS).param("sessionId", sessionId()));

            // Assert: the answer is empty.
            sessionPlans.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        @DisplayName("A session of another user has no plans for the token's user")
        void sessionOfAnotherUser_hasNoPlansForTheToken() throws Exception {
            // Arrange
            // Ada's session wrote a spec, and Bo has a machine of his own.
            Fixture fixture = newOpenFixture();
            Machine boLaptop = registerMachine(fixture.tenant(), fixture.bo(), "bo-laptop");

            // Act: Bo's machine asks for Ada's session.
            ResultActions sessionPlans = machine(boLaptop.token(), get(SESSION_PLANS).param("sessionId", fixture.session()));

            // Assert: Bo gets nothing.
            sessionPlans.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        @DisplayName("A request without a session id is refused")
        void missingSessionId_isRefused() throws Exception {
            // Arrange
            // Ada's session wrote a spec.
            Fixture fixture = newOpenFixture();

            // Act: Ada's machine asks for plans without naming a session.
            ResultActions sessionPlans = machine(fixture.ada().token(), get(SESSION_PLANS));

            // Assert: the request is invalid.
            sessionPlans.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        @Test
        @DisplayName("A session id outside the session id pattern is refused")
        void malformedSessionId_isRefused() throws Exception {
            // Arrange
            // Ada's session wrote a spec.
            Fixture fixture = newOpenFixture();

            // Act: Ada's machine names a session id with spaces.
            ResultActions sessionPlans = machine(fixture.ada().token(),
                    get(SESSION_PLANS).param("sessionId", "not a session"));

            // Assert: the request is invalid.
            sessionPlans.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        @Test
        @DisplayName("A request without a machine token is refused")
        void withoutToken_isRefused() throws Exception {
            // Arrange
            // Any session id.
            String session = sessionId();

            // Act: someone asks for the session's plans without a machine token.
            ResultActions sessionPlans = mockMvc.perform(get(SESSION_PLANS).param("sessionId", session));

            // Assert: the request is refused as unauthenticated.
            sessionPlans.andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("Approving a plan from the terminal of the session that wrote it")
    class ApproveFromSession {

        @Test
        @DisplayName("An open plan is approved, and the answer says so")
        void openPlan_isApproved() throws Exception {
            // Arrange
            // Ada's session wrote a spec nobody has decided.
            Fixture fixture = newOpenFixture();

            // Act: Ada approves version 1 in the session's terminal.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), fixture.session(), 1);

            // Assert: the answer and the stored plan both say the spec is approved at version 1.
            approval.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.planId").value(fixture.planId()))
                    .andExpect(jsonPath("$.data.reviewState").value("APPROVED"))
                    .andExpect(jsonPath("$.data.latestVersionNumber").value(1));
            assertEquals("APPROVED", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("The approval is Ada's own, on the version she read, and already delivered to her session")
        void openPlan_recordsTheUsersApprovalDeliveredToTheSession() throws Exception {
            // Arrange
            // Ada's session wrote a spec nobody has decided.
            Fixture fixture = newOpenFixture();

            // Act: Ada approves version 1 in the session's terminal.
            approve(fixture.ada().token(), fixture.planId(), fixture.session(), 1).andExpect(status().isOk());

            // Assert: one approval by Ada on version 1, without a comment, delivered to her session.
            List<Map<String, Object>> rows = feedbackRows(fixture.planId());
            assertEquals(1, rows.size());
            assertEquals("APPROVE", rows.getFirst().get("decision"));
            assertEquals(fixture.ada().owner().user().getId(), rows.getFirst().get("reviewer_id"));
            assertEquals(1, rows.getFirst().get("version_number"));
            assertNull(rows.getFirst().get("comment"));
            assertNotNull(rows.getFirst().get("delivered_at"));
            assertEquals(fixture.session(), rows.getFirst().get("delivered_session_id"));
        }

        @Test
        @DisplayName("The approval waits for no delivery: the open count stays at zero and the session is served nothing")
        void approval_waitsForNoDelivery() throws Exception {
            // Arrange
            // Ada's session wrote a spec nobody has decided.
            Fixture fixture = newOpenFixture();

            // Act: Ada approves version 1 in the session's terminal.
            approve(fixture.ada().token(), fixture.planId(), fixture.session(), 1).andExpect(status().isOk());

            // Assert: nothing waits for delivery, and the session's pending feedback is empty.
            assertEquals(0, openFeedbackCount(fixture.planId()));
            machine(fixture.ada().token(), get(PENDING).param("sessionId", fixture.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        @DisplayName("A repeated approval keeps the plan approved and records no second approval")
        void twice_recordsOneApproval() throws Exception {
            // Arrange
            // Ada already approved the spec from her terminal.
            Fixture fixture = newOpenFixture();
            approve(fixture.ada().token(), fixture.planId(), fixture.session(), 1).andExpect(status().isOk());

            // Act: the terminal sends the approval again.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), fixture.session(), 1);

            // Assert: the plan stays approved, and there is still one approval.
            approval.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.reviewState").value("APPROVED"));
            assertEquals(1, feedbackRows(fixture.planId()).size());
        }

        @Test
        @DisplayName("Another user's machine may not approve the plan, even naming the session that wrote it")
        void tokenOfAnotherUser_isRefused() throws Exception {
            // Arrange
            // Bo has a machine of his own in Ada's organization.
            Fixture fixture = newOpenFixture();
            Machine boLaptop = registerMachine(fixture.tenant(), fixture.bo(), "bo-laptop");

            // Act: Bo's machine approves Ada's plan from Ada's session.
            ResultActions approval = approve(boLaptop.token(), fixture.planId(), fixture.session(), 1);

            // Assert: refused as a missing right, and nothing is recorded.
            approval.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"));
            assertEquals("OPEN", reviewState(fixture.planId()));
            assertEquals(0, feedbackRows(fixture.planId()).size());
        }

        @Test
        @DisplayName("An agent's machine may not approve, not even the spec its own hosted run wrote: only a person approves from a terminal")
        void tokenOfAnAgent_isRefusedAndRecordsNothing() throws Exception {
            // Arrange
            // An agent with Skills access has a machine token, which its hosted run uses for every Skills request.
            Tenant tenant = newTenant();
            String agentId = createAgent(tenant, "agent " + uniqueSuffix(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC,
                    "SKILLS");
            Machine cloud = registerMachineForUser(tenant, agentId, "cloud");
            // The run's session wrote a spec, which is the agent's own and waits for a verdict.
            String session = sessionId();
            Map<String, Object> batch = batch(cloud, session, remote(), events(1, 1));
            batch.put("plans", List.of(spec()));
            send(cloud.token(), batch).andExpect(status().isOk());
            String planId = specWrittenIn(session);

            // Act: the run approves version 1 with the agent's machine token, naming its own session.
            ResultActions approval = approve(cloud.token(), planId, session, 1);

            // Assert: refused as an action an agent may not take, and the spec still waits for a person's verdict.
            approval.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"));
            assertEquals("OPEN", reviewState(planId));
            assertEquals(0, feedbackRows(planId).size());
        }

        @Test
        @DisplayName("A session may not approve a plan whose latest version a later session wrote")
        void latestVersionFromAnotherSession_isRefused() throws Exception {
            // Arrange
            // A later session of Ada wrote version 2 of the spec.
            Fixture fixture = newOpenFixture();
            writeSecondVersion(fixture, sessionId(), 1);

            // Act: the first session approves version 2.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), fixture.session(), 2);

            // Assert: refused as a missing right, since it did not write that version, and the plan stays open.
            approval.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"));
            assertEquals("OPEN", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("A session Skills never received is refused as not found")
        void unknownSession_isRefusedAsNotFound() throws Exception {
            // Arrange
            // Ada's session wrote version 1 of a spec.
            Fixture fixture = newOpenFixture();

            // Act: Ada approves the spec from a session Skills never received.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), sessionId(), 1);

            // Assert: refused as not found, and the plan stays open.
            approval.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_NF_001"));
            assertEquals("OPEN", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("A plan id nobody has is refused as not found")
        void unknownPlan_isRefusedAsNotFound() throws Exception {
            // Arrange
            // Ada's session wrote version 1 of a spec.
            Fixture fixture = newOpenFixture();

            // Act: Ada approves a plan id nobody has, from her session.
            ResultActions approval = approve(fixture.ada().token(), UUID.randomUUID().toString(), fixture.session(), 1);

            // Assert: refused as not found, and the spec stays open.
            approval.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_NF_001"));
            assertEquals("OPEN", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("A version the plan does not have is refused as not found")
        void unknownVersion_isRefusedAsNotFound() throws Exception {
            // Arrange
            // Ada's session wrote version 1 of a spec.
            Fixture fixture = newOpenFixture();

            // Act: Ada approves version 5, which the spec does not have.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), fixture.session(), 5);

            // Assert: refused as not found, and the plan stays open.
            approval.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_NF_001"));
            assertEquals("OPEN", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("An approval of an older version is refused: the newer version needs its own verdict")
        void olderVersion_isRefused() throws Exception {
            // Arrange
            // The same session wrote version 2 after the user read version 1.
            Fixture fixture = newOpenFixture();
            writeSecondVersion(fixture, fixture.session(), 2);

            // Act: Ada approves version 1.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), fixture.session(), 1);

            // Assert: refused as a conflict, and the plan stays open.
            approval.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_PLN_001"));
            assertEquals("OPEN", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("A plan sent back for changes keeps the reviewer's verdict")
        void planSentBack_keepsTheReviewersVerdict() throws Exception {
            // Arrange
            // Bo sent Ada's spec back for changes.
            Fixture fixture = newFixture();

            // Act: Ada approves the spec from the terminal.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), fixture.session(), 1);

            // Assert: refused as a conflict, and the verdict stays.
            approval.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_PLN_007"));
            assertEquals("CHANGES_REQUESTED", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("A plan closed when its session ended takes no approval from a terminal")
        void closedPlan_isRefused() throws Exception {
            // Arrange
            // Ada's session ended before anyone decided the spec.
            Fixture fixture = newOpenFixture();
            endSession(fixture);

            // Act: Ada approves the spec from the terminal.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), fixture.session(), 1);

            // Assert: refused as a conflict, and the plan stays closed.
            approval.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_PLN_007"));
            assertEquals("CLOSED", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("An approval that names no version is refused")
        void missingVersion_isRefused() throws Exception {
            // Arrange
            // Ada's session wrote a spec.
            Fixture fixture = newOpenFixture();

            // Act: the terminal sends the approval without a version.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), fixture.session(), null);

            // Assert: the request is invalid, and the plan stays open.
            approval.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertEquals("OPEN", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("An approval of a version below 1 is refused")
        void versionBelowOne_isRefused() throws Exception {
            // Arrange
            // Ada's session wrote a spec.
            Fixture fixture = newOpenFixture();

            // Act: the terminal sends the approval of version 0.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), fixture.session(), 0);

            // Assert: the request is invalid, and the plan stays open.
            approval.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertEquals("OPEN", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("An approval from a session id outside the session id pattern is refused")
        void malformedSessionId_isRefused() throws Exception {
            // Arrange
            // Ada's session wrote a spec.
            Fixture fixture = newOpenFixture();

            // Act: the terminal names a session id with spaces.
            ResultActions approval = approve(fixture.ada().token(), fixture.planId(), "not a session", 1);

            // Assert: the request is invalid, and the plan stays open.
            approval.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertEquals("OPEN", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("A request without a machine token is refused")
        void withoutToken_isRefused() throws Exception {
            // Arrange
            // Ada's session wrote a spec.
            Fixture fixture = newOpenFixture();

            // Act: someone approves the spec without a machine token.
            ResultActions approval = mockMvc.perform(post(SESSION_PLANS + "/" + fixture.planId() + "/approval")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("sessionId", fixture.session(), "versionNumber", 1))));

            // Assert: refused as unauthenticated, and the plan stays open.
            approval.andExpect(status().isUnauthorized());
            assertEquals("OPEN", reviewState(fixture.planId()));
        }
    }

    @Nested
    @DisplayName("Receiving a batch of a session from a machine")
    class IngestBatch {

        @Test
        @DisplayName("A plan nobody decided is closed when its session ends")
        void openPlan_isClosedWhenItsSessionEnds() throws Exception {
            // Arrange
            // Ada's session wrote a spec nobody has decided.
            Fixture fixture = newOpenFixture();

            // Act: the session's last batch says it ended.
            endSession(fixture);

            // Assert: the plan is closed.
            assertEquals("CLOSED", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("A plan a reviewer decided keeps its verdict when its session ends")
        void decidedPlan_keepsItsVerdictWhenItsSessionEnds() throws Exception {
            // Arrange
            // Bo sent Ada's spec back for changes.
            Fixture fixture = newFixture();

            // Act: the session's last batch says it ended.
            endSession(fixture);

            // Assert: the verdict stays.
            assertEquals("CHANGES_REQUESTED", reviewState(fixture.planId()));
        }

        @Test
        @DisplayName("An agent's plan stays open when the session that last touched it ends: an owner or admin decides it later")
        void agentPlan_staysOpenWhenTheSessionEnds() throws Exception {
            // Arrange
            // Ada's session wrote a spec, and an agent's plan of a ticket names the same session as its latest.
            Fixture fixture = newOpenFixture();
            String agentPlanId = insertAgentPlanOfTheSession(fixture);

            // Act: the session's last batch says it ended.
            endSession(fixture);

            // Assert: the spec is closed, and the agent's plan still waits for its decision.
            assertEquals("CLOSED", reviewState(fixture.planId()));
            assertEquals("OPEN", reviewState(agentPlanId));
        }
    }
}
