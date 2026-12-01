package com.korur.oba.apps.kaya.agentwork.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * The display name of a run's agent and owner reaches comments on public GitHub repositories, so it is
 * never the user's email address. A run response shows its agent by that same name.
 */
class AgentRunMapperUnitTest {

    private static final String EMAIL = "member@example.com";

    private AgentRunMapper agentRunMapper;

    @BeforeEach
    void setUp() {
        agentRunMapper = new AgentRunMapperImpl();
    }

    private static User userNamed(String firstName, String lastName) {
        UserProfile profile = new UserProfile();
        profile.setFirstName(firstName);
        profile.setLastName(lastName);
        return User.builder().id(UUID.randomUUID()).email(EMAIL).profile(profile).build();
    }

    @Test
    void toDisplayName_firstAndLastName_joinsThem() {
        assertThat(agentRunMapper.toDisplayName(userNamed(" Ada ", "Lovelace"))).isEqualTo("Ada Lovelace");
    }

    @Test
    void toDisplayName_onlyLastName_returnsTheLastName() {
        assertThat(agentRunMapper.toDisplayName(userNamed(" ", "Lovelace"))).isEqualTo("Lovelace");
    }

    @Test
    void toDisplayName_profileWithoutName_returnsTheGenericLabelAndNoEmail() {
        String displayName = agentRunMapper.toDisplayName(userNamed(null, "  "));

        assertThat(displayName).isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
        assertThat(displayName).doesNotContain(EMAIL).doesNotContain("@");
    }

    @Test
    void toDisplayName_noProfile_returnsTheGenericLabelAndNoEmail() {
        User user = User.builder().id(UUID.randomUUID()).email(EMAIL).profile(null).build();

        assertThat(agentRunMapper.toDisplayName(user)).isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
    }

    // An identity provider can copy the email address into the name when the account has no name.
    @Test
    void toDisplayName_emailAsFirstName_skipsItAndNeverShowsTheEmail() {
        assertThat(agentRunMapper.toDisplayName(userNamed(EMAIL, null)))
                .isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
        assertThat(agentRunMapper.toDisplayName(userNamed(EMAIL, "Lovelace"))).isEqualTo("Lovelace");
    }

    private static AgentRun run(UUID agentUserId) {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .ticketId(UUID.randomUUID())
                .agentUserId(agentUserId)
                .kind(AgentRunKind.BUILD)
                .state(AgentRunState.QUEUED)
                .createdAt(Instant.parse("2026-11-30T09:00:00Z"))
                .build();
    }

    @Test
    void toResponse_runWithItsAgent_carriesTheAgentsDisplayName() {
        User agent = userNamed("Builder", null);
        AgentRun run = run(agent.getId());

        AgentRunResponse response = agentRunMapper.toResponse(run, agent, "kaya-session");

        assertThat(response.agentUserId()).isEqualTo(agent.getId());
        assertThat(response.agentName()).isEqualTo("Builder").isEqualTo(agentRunMapper.toAgentRef(agent).name());
        assertThat(response.id()).isEqualTo(run.getId());
        assertThat(response.kind()).isEqualTo(AgentRunKind.BUILD);
        assertThat(response.kayaSessionId()).isEqualTo("kaya-session");
    }

    @Test
    void toResponse_agentWithoutName_carriesTheGenericLabelAndNoEmail() {
        User agent = userNamed(EMAIL, null);

        AgentRunResponse response = agentRunMapper.toResponse(run(agent.getId()), agent, null);

        assertThat(response.agentName()).isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
    }

    @Test
    void toResponse_deletedAgent_carriesNoNameButKeepsTheAgentId() {
        UUID deletedAgentId = UUID.randomUUID();

        AgentRunResponse response = agentRunMapper.toResponse(run(deletedAgentId), null, null);

        assertThat(response.agentName()).isNull();
        assertThat(response.agentUserId()).isEqualTo(deletedAgentId);
    }
}
