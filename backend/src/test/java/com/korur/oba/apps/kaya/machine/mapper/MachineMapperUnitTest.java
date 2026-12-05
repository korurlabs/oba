package com.korur.oba.apps.kaya.machine.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.machine.dto.response.MachineResponse;
import com.korur.oba.apps.kaya.machine.entity.Machine;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.identity.enums.AgentRole;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * A machine names the kind of its user, so a member who cannot read the agent list still sees that a
 * machine belongs to an agent and under which name.
 */
class MachineMapperUnitTest {

    private MachineMapper machineMapper;

    @BeforeEach
    void setUp() {
        machineMapper = new MachineMapperImpl();
    }

    @Test
    void toResponse_personsMachine_isHumanWithThePersonsName() {
        // Arrange
        User person = User.builder()
                .email("ada@example.com")
                .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build())
                .build();
        person.setId(UUID.randomUUID());
        Machine machine = machineOf(person, "ada-macbook");

        // Act
        MachineResponse response = machineMapper.toResponse(machine, null, null, null);

        // Assert
        assertEquals(machine.getId(), response.id());
        assertEquals(person.getId(), response.userId());
        assertEquals(UserKind.HUMAN, response.userKind());
        assertEquals("Ada Lovelace", response.userDisplayName());
        assertEquals("ada-macbook", response.machineName());
    }

    @Test
    void toResponse_agentsMachine_isAgentWithTheAgentsName() {
        // Arrange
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
        Machine machine = machineOf(agent, "cloud");

        // Act
        MachineResponse response = machineMapper.toResponse(machine, null, null, null);

        // Assert
        assertEquals(agent.getId(), response.userId());
        assertEquals(UserKind.AGENT, response.userKind());
        assertEquals("Scout", response.userDisplayName());
        assertEquals("cloud", response.machineName());
    }

    private static Machine machineOf(User owner, String machineName) {
        Machine machine = Machine.builder()
                .organizationId(UUID.randomUUID())
                .user(owner)
                .machineName(machineName)
                .build();
        machine.setId(UUID.randomUUID());
        return machine;
    }
}
