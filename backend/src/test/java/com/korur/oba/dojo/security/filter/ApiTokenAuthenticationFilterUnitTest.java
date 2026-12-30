package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;
import com.korur.oba.dojo.security.token.TestTokenKinds;
import com.korur.oba.dojo.security.token.authentication.ApiTokenAuthentication;
import com.korur.oba.dojo.security.token.constant.ApiTokenConstant;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.dojo.security.token.enums.ApiTokenKind;
import com.korur.oba.dojo.security.token.helper.ApiTokenKindRegistry;
import com.korur.oba.dojo.security.token.helper.ApiTokenRateLimiter;
import com.korur.oba.dojo.security.token.service.ApiTokenQueryService;
import com.korur.oba.dojo.security.token.service.ApiTokenService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApiTokenAuthenticationFilterUnitTest {

    private static final String AGENT_TOKEN = "oat_" + "A".repeat(43);
    private static final String MACHINE_TOKEN = "skt_" + "B".repeat(43);

    @Mock
    private ApiTokenQueryService apiTokenQueryService;

    @Mock
    private ApiTokenService apiTokenService;

    @Mock
    private LoggingService loggingService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TestTokenKinds.MachineLikeHandler machineHandler = new TestTokenKinds.MachineLikeHandler();
    private ApiTokenKindRegistry registry;
    private ApiTokenAuthenticationFilter filter;
    private MockHttpServletResponse response;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        registry = TestTokenKinds.registryOf(machineHandler, new TestTokenKinds.AgentLikeHandler());
        // One fixed instant, so every request of a test falls in the same budget window.
        ApiTokenRateLimiter rateLimiter = new ApiTokenRateLimiter(
                Clock.fixed(Instant.parse("2026-11-29T09:00:00Z"), ZoneOffset.UTC));
        filter = new ApiTokenAuthenticationFilter(registry, apiTokenQueryService, apiTokenService, rateLimiter,
                objectMapper, loggingService);
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static MockHttpServletRequest request(String method, String path, String bearer) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        if (bearer != null) {
            request.addHeader("Authorization", "Bearer " + bearer);
        }
        return request;
    }

    private static ApiToken token(ApiTokenKind kind) {
        return ApiToken.builder()
                .id(UUID.randomUUID())
                .kind(kind)
                .subjectId(UUID.randomUUID())
                .userId(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .build();
    }

    private String errorCode() throws Exception {
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        return body.path("error").path("code").asText();
    }

    @Test
    void matcher_selectsAcceptedPrefixesAndReservedPathsOnly() {
        ApiTokenRequestMatcher matcher = new ApiTokenRequestMatcher(registry);

        assertTrue(matcher.matches(request("GET", "/kazan/tickets", AGENT_TOKEN)));
        assertTrue(matcher.matches(request("POST", "/skills/ingest/batches", "eyJhbGciOiJSUzI1NiJ9.e30.sig")));
        assertFalse(matcher.matches(request("GET", "/kazan/tickets", "eyJhbGciOiJSUzI1NiJ9.e30.sig")));
        assertFalse(matcher.matches(request("GET", "/kazan/tickets", null)));
    }

    @Test
    void matcher_noKindRegistered_selectsNothing() {
        ApiTokenRequestMatcher matcher = new ApiTokenRequestMatcher(TestTokenKinds.registryOf());

        assertFalse(matcher.matches(request("GET", "/kazan/tickets", AGENT_TOKEN)));
        assertFalse(matcher.matches(request("POST", "/skills/ingest/batches", MACHINE_TOKEN)));
    }

    @Test
    void doFilter_liveAgentToken_setsTheKindsPrincipalAndMarksTheUse() throws Exception {
        ApiToken token = token(ApiTokenKind.AGENT);
        when(apiTokenQueryService.authenticate(AGENT_TOKEN)).thenReturn(token);
        MockHttpServletRequest request = request("GET", "/kazan/tickets", AGENT_TOKEN);

        filter.doFilter(request, response, chain);

        assertEquals(request, chain.getRequest());
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        ApiTokenAuthentication tokenAuthentication = assertInstanceOf(ApiTokenAuthentication.class, authentication);
        assertEquals(ApiTokenKind.AGENT, tokenAuthentication.getKind());
        assertEquals(token.getUserId(), tokenAuthentication.getPrincipal().userId());
        assertEquals(token.getOrganizationId(), tokenAuthentication.getPrincipal().organizationId());
        assertNull(tokenAuthentication.getCredentials());
        verify(apiTokenService).markUsed(token.getId());
    }

    @Test
    void doFilter_jwtOnAReservedPath_answersTheReservingKindsError() throws Exception {
        filter.doFilter(request("GET", "/skills/delivery/conventions", "eyJhbGciOiJSUzI1NiJ9.e30.sig"), response, chain);

        assertEquals(401, response.getStatus());
        assertEquals("TST_AUT_001", errorCode());
        assertNull(chain.getRequest());
        verifyNoInteractions(apiTokenQueryService);
    }

    @Test
    void doFilter_agentTokenOnAPathReservedForMachines_isRefused() throws Exception {
        filter.doFilter(request("POST", "/skills/ingest/batches", AGENT_TOKEN), response, chain);

        assertEquals(401, response.getStatus());
        assertEquals("TST_AUT_001", errorCode());
        verifyNoInteractions(apiTokenQueryService);
    }

    @Test
    void doFilter_machineTokenOutsideItsReservedPaths_isRefused() throws Exception {
        filter.doFilter(request("GET", "/kazan/tickets", MACHINE_TOKEN), response, chain);

        assertEquals(401, response.getStatus());
        assertEquals("TST_AUT_001", errorCode());
        verifyNoInteractions(apiTokenQueryService);
    }

    @Test
    void doFilter_agentTokenOnAPathRefusedToItsKind_answers403AfterMarkingTheUse() throws Exception {
        ApiToken token = token(ApiTokenKind.AGENT);
        when(apiTokenQueryService.authenticate(AGENT_TOKEN)).thenReturn(token);
        String path = "/skills/lessons/" + UUID.randomUUID();

        filter.doFilter(request("PUT", path, AGENT_TOKEN), response, chain);

        assertEquals(403, response.getStatus());
        assertEquals("TST_SEC_001", errorCode());
        assertEquals("SKILLS_ACCESS", objectMapper.readTree(response.getContentAsString())
                .path("error").path("errorValues").path("action").asText());
        assertNull(chain.getRequest());
        verify(apiTokenService).markUsed(token.getId());
        verify(loggingService).warn(any(), eq(LogLayer.FILTER), eq(SecurityLogConstant.API_TOKEN_ON_REFUSED_PATH),
                eq(ApiTokenKind.AGENT), eq(token.getId()), eq(token.getUserId()), eq("PUT"), eq(path),
                eq(Map.of("action", "SKILLS_ACCESS")));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void doFilter_unknownAgentTokenOnAPathRefusedToItsKind_answersTheKinds401() throws Exception {
        when(apiTokenQueryService.authenticate(AGENT_TOKEN)).thenThrow(new UnauthorizedException());

        filter.doFilter(request("GET", "/skills/sessions/s-1/events", AGENT_TOKEN), response, chain);

        assertEquals(401, response.getStatus());
        assertEquals("TST_AUT_002", errorCode());
        assertNull(chain.getRequest());
    }

    @Test
    void doFilter_machineTokenOnItsDeliveryPath_isNotRefusedByTheAgentsSkillsRefusal() throws Exception {
        ApiToken token = token(ApiTokenKind.SKILLS_MACHINE);
        when(apiTokenQueryService.authenticate(MACHINE_TOKEN)).thenReturn(token);

        filter.doFilter(request("GET", "/skills/delivery/conventions", MACHINE_TOKEN), response, chain);

        assertEquals(200, response.getStatus());
        ApiTokenAuthentication authentication = assertInstanceOf(ApiTokenAuthentication.class,
                SecurityContextHolder.getContext().getAuthentication());
        assertEquals(ApiTokenKind.SKILLS_MACHINE, authentication.getKind());
    }

    @Test
    void doFilter_refusedToken_answersTheKindsErrorAndMarksNothing() throws Exception {
        when(apiTokenQueryService.authenticate(AGENT_TOKEN)).thenThrow(new UnauthorizedException());

        filter.doFilter(request("GET", "/kazan/tickets", AGENT_TOKEN), response, chain);

        assertEquals(401, response.getStatus());
        assertEquals("TST_AUT_002", errorCode());
        verify(apiTokenService, never()).markUsed(any());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void doFilter_subjectNoLongerActive_answersTheKindsError() throws Exception {
        ApiToken token = token(ApiTokenKind.SKILLS_MACHINE);
        machineHandler.retiredSubjectId = token.getSubjectId();
        when(apiTokenQueryService.authenticate(MACHINE_TOKEN)).thenReturn(token);

        filter.doFilter(request("POST", "/skills/ingest/batches", MACHINE_TOKEN), response, chain);

        assertEquals(401, response.getStatus());
        assertEquals("TST_AUT_001", errorCode());
        verify(apiTokenService, never()).markUsed(any());
    }

    @Test
    void doFilter_bodyOverTheKindsLimit_answers413AfterMarkingTheUse() throws Exception {
        ApiToken token = token(ApiTokenKind.SKILLS_MACHINE);
        when(apiTokenQueryService.authenticate(MACHINE_TOKEN)).thenReturn(token);
        MockHttpServletRequest request = request("POST", "/skills/ingest/batches", MACHINE_TOKEN);
        request.setContent("x".repeat(TestTokenKinds.MACHINE_BODY_LIMIT + 1).getBytes(StandardCharsets.UTF_8));

        filter.doFilter(request, response, chain);

        assertEquals(413, response.getStatus());
        assertEquals("TST_API_001", errorCode());
        verify(apiTokenService).markUsed(token.getId());
        assertNull(chain.getRequest());
    }

    @Test
    void doFilter_bodyWithinTheKindsLimit_isServedAgainToTheController() throws Exception {
        ApiToken token = token(ApiTokenKind.SKILLS_MACHINE);
        when(apiTokenQueryService.authenticate(MACHINE_TOKEN)).thenReturn(token);
        MockHttpServletRequest request = request("POST", "/skills/ingest/batches", MACHINE_TOKEN);
        byte[] body = "{\"a\":1}".getBytes(StandardCharsets.UTF_8);
        request.setContent(body);

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertEquals(new String(body, StandardCharsets.UTF_8),
                new String(chain.getRequest().getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    void doFilter_agentTokenOverItsKindsBudget_answers429WithTheWaitOnlyAfterMarkingTheUse() throws Exception {
        ApiToken token = token(ApiTokenKind.AGENT);
        when(apiTokenQueryService.authenticate(AGENT_TOKEN)).thenReturn(token);
        for (int sent = 1; sent <= TestTokenKinds.AGENT_REQUESTS_PER_MINUTE; sent++) {
            MockHttpServletResponse served = new MockHttpServletResponse();
            MockFilterChain servedChain = new MockFilterChain();
            filter.doFilter(request("GET", "/kazan/tickets", AGENT_TOKEN), served, servedChain);
            assertEquals(200, served.getStatus(), "request " + sent);
            assertNotNull(servedChain.getRequest(), "request " + sent);
        }

        filter.doFilter(request("GET", "/kazan/tickets", AGENT_TOKEN), response, chain);

        assertEquals(429, response.getStatus());
        assertEquals("TST_API_002", errorCode());
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        // The budget is not in the body; the wait is named only in Retry-After.
        assertTrue(body.path("error").path("errorValues").isNull());
        // The clock stands still, so the whole window is left.
        assertEquals(Long.toString(ApiTokenConstant.RATE_WINDOW_SECONDS), response.getHeader(HttpHeaders.RETRY_AFTER));
        assertNull(chain.getRequest());
        verify(apiTokenService, times(TestTokenKinds.AGENT_REQUESTS_PER_MINUTE + 1)).markUsed(token.getId());
    }

    @Test
    void doFilter_agentTokenOverItsBudgetOnAPathRefusedToItsKind_answers429() throws Exception {
        ApiToken token = token(ApiTokenKind.AGENT);
        when(apiTokenQueryService.authenticate(AGENT_TOKEN)).thenReturn(token);
        for (int sent = 1; sent <= TestTokenKinds.AGENT_REQUESTS_PER_MINUTE; sent++) {
            MockHttpServletResponse refused = new MockHttpServletResponse();
            filter.doFilter(request("GET", "/skills/lessons", AGENT_TOKEN), refused, new MockFilterChain());
            assertEquals(403, refused.getStatus(), "request " + sent);
        }

        filter.doFilter(request("GET", "/skills/lessons", AGENT_TOKEN), response, chain);

        assertEquals(429, response.getStatus());
        assertEquals("TST_API_002", errorCode());
    }

    @Test
    void doFilter_budgetOfOneAgentToken_doesNotCountForAnother() throws Exception {
        String otherToken = "oat_" + "C".repeat(43);
        ApiToken busy = token(ApiTokenKind.AGENT);
        ApiToken quiet = token(ApiTokenKind.AGENT);
        when(apiTokenQueryService.authenticate(AGENT_TOKEN)).thenReturn(busy);
        when(apiTokenQueryService.authenticate(otherToken)).thenReturn(quiet);
        for (int sent = 0; sent <= TestTokenKinds.AGENT_REQUESTS_PER_MINUTE; sent++) {
            filter.doFilter(request("GET", "/kazan/tickets", AGENT_TOKEN), new MockHttpServletResponse(),
                    new MockFilterChain());
        }

        filter.doFilter(request("GET", "/kazan/tickets", otherToken), response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void doFilter_tokenOfAKindWithoutBudget_isNeverRateLimitedInTheFilter() throws Exception {
        ApiToken token = token(ApiTokenKind.SKILLS_MACHINE);
        when(apiTokenQueryService.authenticate(MACHINE_TOKEN)).thenReturn(token);
        for (int sent = 0; sent <= TestTokenKinds.AGENT_REQUESTS_PER_MINUTE; sent++) {
            filter.doFilter(request("POST", "/skills/ingest/batches", MACHINE_TOKEN), new MockHttpServletResponse(),
                    new MockFilterChain());
        }

        filter.doFilter(request("POST", "/skills/ingest/batches", MACHINE_TOKEN), response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }
}
