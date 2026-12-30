package com.korur.oba.apps.kazan.agenttokenexpiry.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.kazan.agenttokenexpiry.constant.AgentTokenExpiryAlertConstant;
import com.korur.oba.apps.kazan.agenttokenexpiry.service.AgentTokenExpiryAlertService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.dojo.security.token.service.ApiTokenQueryService;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The agent token expiry alerts against the real schema: which tokens the daily run reads, and
 * the record that keeps one token to one incident.
 *
 * The read finds an agent's own token and its cloud key (a Skills machine token whose user is the
 * agent) that end within 30 days, the 30th day included, and leaves out a token 31 days away, a
 * revoked one, an expired one and a person's machine token. Raising the alert opens one P1
 * incident ticket, created by the Oba system actor on the board the organization routes agent
 * alerts to, and leaves one record of the token; a later run adds neither, also after the ticket
 * was closed. A report that fails leaves no record, so the next run raises the incident.
 *
 * Other test classes share the database, so every read is narrowed to this test's organization.
 */
class AgentTokenExpiryAlertIT extends AbstractAgentIT {

    @Autowired
    private ApiTokenQueryService apiTokenQueryService;

    @Autowired
    private AgentTokenExpiryAlertService agentTokenExpiryAlertService;

    private Tenant tenant;
    private UUID boardId;
    private User owner;
    private Instant now;
    private Instant until;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        owner = tenant.owner().getUser();
        String prefix = "T" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = UUID.fromString(read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id"));
        // The database keeps microseconds, so the window ends on an instant it can store exactly.
        now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        until = now.plus(AgentTokenExpiryAlertConstant.ALERT_LEAD);
    }

    private void routeAgentAlertsToTheBoard() {
        jdbcTemplate.update("INSERT INTO kazan.alert_routes (id, system_key, board_id, organization_id) "
                        + "VALUES (?, ?, ?, ?)", UUID.randomUUID(), AgentTokenExpiryAlertConstant.INCIDENT_SYSTEM,
                boardId, tenant.organization().getId());
    }

    private User ownedAgent(String name) {
        User agent = insertAgent(tenant, name);
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ? WHERE id = ?", owner.getId(),
                agent.getId());
        return agent;
    }

    private UUID agentToken(User agent, Instant expiresAt, Instant revokedAt) {
        return insertToken("AGENT", agent.getId(), agent.getId(), "oat_", expiresAt, revokedAt);
    }

    private UUID cloudKey(User user, Instant expiresAt) {
        return insertToken("SKILLS_MACHINE", UUID.randomUUID(), user.getId(), "skt_", expiresAt, null);
    }

    private UUID insertToken(String kind, UUID subjectId, UUID userId, String kindPrefix, Instant expiresAt,
                             Instant revokedAt) {
        UUID tokenId = UUID.randomUUID();
        byte[] hash = new byte[32];
        ThreadLocalRandom.current().nextBytes(hash);
        jdbcTemplate.update("INSERT INTO dojo.api_tokens (id, kind, subject_id, user_id, organization_id, "
                        + "token_prefix, token_hash, expires_at, revoked_at) "
                        + "VALUES (?, ?::apitoken_api_token_kind_enum, ?, ?, ?, ?, ?, ?, ?)",
                tokenId, kind, subjectId, userId, tenant.organization().getId(), kindPrefix + "AbCdEfGh",
                HexFormat.of().formatHex(hash), OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC),
                revokedAt == null ? null : OffsetDateTime.ofInstant(revokedAt, ZoneOffset.UTC));
        return tokenId;
    }

    /** The tokens the daily run reads now, of this test's organization only. */
    private List<ApiToken> endingTokens() {
        return apiTokenQueryService.findLiveOfAgentsEndingBetween(now, until).stream()
                .filter((ApiToken token) -> tenant.organization().getId().equals(token.getOrganizationId()))
                .toList();
    }

    private ApiToken endingToken(UUID tokenId) {
        return endingTokens().stream()
                .filter((ApiToken token) -> tokenId.equals(token.getId()))
                .findFirst()
                .orElseThrow();
    }

    private List<Map<String, Object>> incidentTickets(UUID tokenId) {
        return jdbcTemplate.queryForList("SELECT t.id, t.priority::text AS priority, t.type::text AS type, "
                        + "a.type::text AS creator, t.title, t.description FROM kazan.tickets t "
                        + "JOIN kazan.system_actors a ON a.id = t.created_by_system_actor_id "
                        + "WHERE t.board_id = ? AND t.incident_key = ?", boardId,
                AgentTokenExpiryAlertConstant.INCIDENT_KEY_PREFIX + tokenId);
    }

    private long records(UUID tokenId) {
        Long count = jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.agent_token_expiry_alerts "
                + "WHERE api_token_id = ? AND organization_id = ?", Long.class, tokenId, tenant.organization().getId());
        return count == null ? 0 : count;
    }

    @Test
    void findLiveOfAgentsEndingBetween_tokensAroundTheWindow_findsOnlyTheAgentsLiveTokensEndingWithinThirtyDays() {
        // Arrange
        User agent = ownedAgent("Triage bot " + uniqueSuffix());
        UUID onTheThirtiethDay = agentToken(agent, until, null);
        UUID agentsCloudKey = cloudKey(agent, now.plus(Duration.ofDays(29)));
        agentToken(ownedAgent("Far bot " + uniqueSuffix()), now.plus(Duration.ofDays(31)), null);
        agentToken(ownedAgent("Revoked bot " + uniqueSuffix()), now.plus(Duration.ofDays(10)),
                now.minus(Duration.ofHours(1)));
        agentToken(ownedAgent("Expired bot " + uniqueSuffix()), now.minus(Duration.ofDays(1)), null);
        agentToken(ownedAgent("Ending now bot " + uniqueSuffix()), now, null);
        cloudKey(tenant.member().getUser(), now.plus(Duration.ofDays(5)));

        // Act
        List<ApiToken> found = endingTokens();

        // Assert
        assertThat(found).extracting(ApiToken::getId).containsExactly(agentsCloudKey, onTheThirtiethDay);
    }

    @Test
    void raiseAlert_agentTokenEndingWithinThirtyDays_opensOneIncidentNamingTheAgentAndOwnerAndRecordsTheToken() {
        // Arrange
        routeAgentAlertsToTheBoard();
        String agentName = "Triage bot " + uniqueSuffix();
        UUID tokenId = agentToken(ownedAgent(agentName), until, null);

        // Act
        boolean raised = agentTokenExpiryAlertService.raiseAlert(endingToken(tokenId));

        // Assert
        assertThat(raised).isTrue();
        List<Map<String, Object>> tickets = incidentTickets(tokenId);
        assertThat(tickets).hasSize(1);
        assertThat(tickets.getFirst()).containsEntry("priority", "P1").containsEntry("type", "INCIDENT")
                .containsEntry("creator", "OBA");
        assertThat((String) tickets.getFirst().get("title")).startsWith("Token of agent " + agentName + " ends on ");
        assertThat((String) tickets.getFirst().get("description")).contains("Agent: " + agentName)
                .contains("Owner: " + owner.getEmail());
        assertThat(records(tokenId)).isEqualTo(1);
    }

    @Test
    void raiseAlert_cloudKeyEndingWithinThirtyDays_opensOneIncidentForTheCloudKey() {
        // Arrange
        routeAgentAlertsToTheBoard();
        String agentName = "Recorder bot " + uniqueSuffix();
        UUID keyId = cloudKey(ownedAgent(agentName), now.plus(Duration.ofDays(12)));

        // Act
        boolean raised = agentTokenExpiryAlertService.raiseAlert(endingToken(keyId));

        // Assert
        assertThat(raised).isTrue();
        List<Map<String, Object>> tickets = incidentTickets(keyId);
        assertThat(tickets).hasSize(1);
        assertThat((String) tickets.getFirst().get("title"))
                .startsWith("Cloud key of agent " + agentName + " ends on ");
        assertThat(records(keyId)).isEqualTo(1);
    }

    @Test
    void raiseAlert_nextDailyRunAfterTheTicketWasClosed_opensNoSecondIncidentAndRecordsNothingMore() {
        // Arrange
        routeAgentAlertsToTheBoard();
        UUID tokenId = agentToken(ownedAgent("Triage bot " + uniqueSuffix()), now.plus(Duration.ofDays(20)), null);
        agentTokenExpiryAlertService.raiseAlert(endingToken(tokenId));
        jdbcTemplate.update("UPDATE kazan.tickets SET status = 'DONE' WHERE id = ?",
                incidentTickets(tokenId).getFirst().get("id"));

        // Act
        boolean raised = agentTokenExpiryAlertService.raiseAlert(endingToken(tokenId));

        // Assert
        assertThat(raised).isFalse();
        assertThat(incidentTickets(tokenId)).hasSize(1);
        assertThat(records(tokenId)).isEqualTo(1);
    }

    @Test
    void raiseAlert_noBoardForTheIncident_leavesNoRecordSoTheNextRunRaisesIt() {
        // Arrange
        UUID tokenId = agentToken(ownedAgent("Triage bot " + uniqueSuffix()), now.plus(Duration.ofDays(15)), null);
        ApiToken token = endingToken(tokenId);

        // Act
        Throwable failure = catchThrowable(() -> agentTokenExpiryAlertService.raiseAlert(token));
        long recordsAfterFailure = records(tokenId);
        routeAgentAlertsToTheBoard();
        boolean raisedNextRun = agentTokenExpiryAlertService.raiseAlert(endingToken(tokenId));

        // Assert
        assertThat(failure).isInstanceOf(NotFoundException.class);
        assertThat(recordsAfterFailure).isZero();
        assertThat(raisedNextRun).isTrue();
        assertThat(incidentTickets(tokenId)).hasSize(1);
        assertThat(records(tokenId)).isEqualTo(1);
    }
}
