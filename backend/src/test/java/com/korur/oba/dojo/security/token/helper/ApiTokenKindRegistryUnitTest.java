package com.korur.oba.dojo.security.token.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.dojo.security.token.TestTokenKinds;
import com.korur.oba.dojo.security.token.enums.ApiTokenKind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiTokenKindRegistryUnitTest {

    private final ApiTokenKindRegistry registry = TestTokenKinds.registryOf(
            new TestTokenKinds.MachineLikeHandler(), new TestTokenKinds.AgentLikeHandler());

    @Test
    void findByToken_prefixOfAnAcceptedKind_findsItsHandler() {
        assertEquals(ApiTokenKind.AGENT, registry.findByToken("oat_anything").orElseThrow().kind());
        assertEquals(ApiTokenKind.SKILLS_MACHINE, registry.findByToken("skt_anything").orElseThrow().kind());
    }

    @Test
    void findByToken_jwtOrNull_findsNothing() {
        assertTrue(registry.findByToken("eyJhbGciOiJSUzI1NiJ9.e30.sig").isEmpty());
        assertTrue(registry.findByToken(null).isEmpty());
    }

    @Test
    void findByToken_kindWithoutHandler_findsNothing() {
        ApiTokenKindRegistry agentOnly = TestTokenKinds.registryOf(new TestTokenKinds.AgentLikeHandler());

        assertTrue(agentOnly.findByToken("skt_anything").isEmpty());
    }

    @Test
    void emptyRegistry_acceptsNoKind() {
        ApiTokenKindRegistry empty = TestTokenKinds.registryOf();

        assertTrue(empty.handlers().isEmpty());
        assertTrue(empty.findByToken("oat_anything").isEmpty());
        assertTrue(empty.findByReservedPath("/skills/ingest/batches").isEmpty());
    }

    @Test
    void findByReservedPath_matchesTheReservingKindOnly() {
        assertEquals(ApiTokenKind.SKILLS_MACHINE, registry.findByReservedPath("/skills/delivery/conventions").orElseThrow().kind());
        assertTrue(registry.findByReservedPath("/kazan/tickets").isEmpty());
    }

    @Test
    void findRefusal_pathTheKindIsRefusedOn_findsTheKindsRefusal() {
        assertEquals("TST_SEC_001", registry.findRefusal(ApiTokenKind.AGENT, "/skills/lessons/1")
                .orElseThrow().refusedError().getCode());
        assertTrue(registry.findRefusal(ApiTokenKind.AGENT, "/skills").isPresent());
    }

    @Test
    void findRefusal_pathOfTheSecondRefusedGroup_findsThatGroup() {
        Map<String, Object> githubValues = registry.findRefusal(ApiTokenKind.AGENT, "/kazan/github/repositories")
                .orElseThrow().errorValues();
        Map<String, Object> secondPatternValues = registry.findRefusal(ApiTokenKind.AGENT,
                "/kazan/pull-request-shares/1").orElseThrow().errorValues();
        Map<String, Object> skillsValues = registry.findRefusal(ApiTokenKind.AGENT, "/skills/lessons/1")
                .orElseThrow().errorValues();

        assertEquals(Map.of("action", "KAZAN_GITHUB_ACCESS"), githubValues);
        assertEquals(Map.of("action", "KAZAN_GITHUB_ACCESS"), secondPatternValues);
        assertEquals(Map.of("action", "SKILLS_ACCESS"), skillsValues);
    }

    @Test
    void findRefusal_otherPathOrKindWithoutRefusals_findsNothing() {
        assertTrue(registry.findRefusal(ApiTokenKind.AGENT, "/kazan/tickets").isEmpty());
        assertTrue(registry.findRefusal(ApiTokenKind.AGENT, "/skillsk").isEmpty());
        assertTrue(registry.findRefusal(ApiTokenKind.SKILLS_MACHINE, "/skills/delivery/conventions").isEmpty());
    }

    @Test
    void isExemptEndpoint_matchesMethodAndPathTogether() {
        assertTrue(registry.isExemptEndpoint(ApiTokenKind.AGENT, "GET", "/users/me"));
        assertFalse(registry.isExemptEndpoint(ApiTokenKind.AGENT, "PUT", "/users/me"));
        assertFalse(registry.isExemptEndpoint(ApiTokenKind.AGENT, "DELETE", "/users/me"));
        assertFalse(registry.isExemptEndpoint(ApiTokenKind.AGENT, "GET", "/users/me/avatar"));
        assertFalse(registry.isExemptEndpoint(ApiTokenKind.SKILLS_MACHINE, "GET", "/users/me"));
    }

    @Test
    void twoHandlersForOneKind_failsAtStartup() {
        assertThrows(IllegalStateException.class, () -> TestTokenKinds.registryOf(
                new TestTokenKinds.AgentLikeHandler(), new TestTokenKinds.AgentLikeHandler()));
    }
}
