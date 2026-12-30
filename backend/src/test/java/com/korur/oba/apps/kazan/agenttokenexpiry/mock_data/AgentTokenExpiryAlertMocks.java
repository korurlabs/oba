package com.korur.oba.apps.kazan.agenttokenexpiry.mock_data;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.dojo.security.token.enums.ApiTokenKind;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Builders for the agents, owners and tokens the agent token expiry alert tests use.
 */
public final class AgentTokenExpiryAlertMocks {

    public static final String TOKEN_PREFIX = "oat_AbCdEfGh";
    public static final String CLOUD_KEY_PREFIX = "kyt_AbCdEfGh";

    private AgentTokenExpiryAlertMocks() {
        throw new UnsupportedOperationException("Utility class");
    }

    /** A person who may own agents. */
    public static User person(String firstName, String lastName) {
        User user = User.builder()
                .email(firstName.toLowerCase() + "@example.com")
                .profile(UserProfile.builder().firstName(firstName).lastName(lastName).build())
                .build();
        user.setId(UUID.randomUUID());
        return user;
    }

    /** An agent of the organization, owned by the given person or by nobody when ownerUserId is null. */
    public static User agent(String name, UUID organizationId, UUID ownerUserId) {
        User agent = User.builder()
                .email("agent@agents.oba.invalid")
                .kind(UserKind.AGENT)
                .profile(UserProfile.builder().firstName(name).build())
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).ownerUserId(ownerUserId).build())
                .build();
        agent.setId(UUID.randomUUID());
        return agent;
    }

    /** The agent's own token, ending at the given instant. */
    public static ApiToken agentToken(User agent, Instant expiresAt) {
        return token(ApiTokenKind.AGENT, agent.getId(), agent, TOKEN_PREFIX, expiresAt);
    }

    /** The Skills machine token of a machine registered for the agent, ending at the given instant. */
    public static ApiToken cloudKey(User agent, Instant expiresAt) {
        return token(ApiTokenKind.SKILLS_MACHINE, UUID.randomUUID(), agent, CLOUD_KEY_PREFIX, expiresAt);
    }

    private static ApiToken token(ApiTokenKind kind, UUID subjectId, User agent, String prefix, Instant expiresAt) {
        return ApiToken.builder()
                .id(UUID.randomUUID())
                .kind(kind)
                .subjectId(subjectId)
                .userId(agent.getId())
                .organizationId(agent.getAgentDetail().getOrganizationId())
                .tokenPrefix(prefix)
                .tokenHash("0".repeat(64))
                .expiresAt(expiresAt)
                .build();
    }
}
