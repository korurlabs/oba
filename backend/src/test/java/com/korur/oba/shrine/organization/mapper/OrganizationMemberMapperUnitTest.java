package com.korur.oba.shrine.organization.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.identity.enums.AgentRole;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationMemberResponse;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

class OrganizationMemberMapperUnitTest {

    private OrganizationMemberMapper organizationMemberMapper;

    @BeforeEach
    void setUp() {
        organizationMemberMapper = new OrganizationMemberMapperImpl();
    }

    private OrganizationMember member(User user) {
        OrganizationMember member = OrganizationMember.builder()
                .user(user)
                .role(OrganizationMemberRole.MEMBER)
                .status(OrganizationMemberStatus.ACTIVE)
                .build();
        member.setId(UUID.randomUUID());
        return member;
    }

    @Test
    void toResponse_person_isHumanWithoutAgentFields() {
        // Arrange
        User person = User.builder().email("ada@example.com").build();
        person.setId(UUID.randomUUID());

        // Act
        OrganizationMemberResponse response = organizationMemberMapper.toResponse(member(person));

        // Assert
        assertEquals(UserKind.HUMAN, response.kind());
        assertNull(response.agentRole());
        assertNull(response.agentFlow());
        assertNull(response.agentProvider());
    }

    @Test
    void toResponse_agent_carriesKindRoleFlowAndProvider() {
        // Arrange
        User agent = User.builder()
                .email("agent@agents.oba.invalid")
                .kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder()
                        .role(AgentRole.CYBERSECURITY_ENGINEER)
                        .flow(AgentFlow.ROUTINE)
                        .provider(AgentProvider.ANTHROPIC)
                        .organizationId(UUID.randomUUID())
                        .build())
                .build();
        agent.setId(UUID.randomUUID());

        // Act
        OrganizationMemberResponse response = organizationMemberMapper.toResponse(member(agent));

        // Assert
        assertEquals(UserKind.AGENT, response.kind());
        assertEquals(AgentRole.CYBERSECURITY_ENGINEER, response.agentRole());
        assertEquals(AgentFlow.ROUTINE, response.agentFlow());
        assertEquals(AgentProvider.ANTHROPIC, response.agentProvider());
        assertEquals(agent.getId(), response.userId());
    }

    @Nested
    @DisplayName("updateEntity: applies a member update as a full update")
    class UpdateEntity {

        @Test
        @DisplayName("The given positions replace the stored ones in the collection Hibernate tracks")
        void newPositions_replaceTheStoredOnesInPlace() {
            // Arrange: a person who is the CTO.
            User person = User.builder().email("ada@example.com").build();
            person.setId(UUID.randomUUID());
            OrganizationMember member = member(person);
            member.getPositions().add(OrganizationMemberPosition.CTO);
            Set<OrganizationMemberPosition> trackedPositions = member.getPositions();

            // Act
            organizationMemberMapper.updateEntity(member, new OrganizationMemberUpdateRequest(
                    List.of(OrganizationMemberPosition.DPO, OrganizationMemberPosition.CISO)));

            // Assert: the same collection now holds only the new positions.
            assertSame(trackedPositions, member.getPositions());
            assertEquals(Set.of(OrganizationMemberPosition.CISO, OrganizationMemberPosition.DPO),
                    member.getPositions());
        }

        @Test
        @DisplayName("An empty list clears every position")
        void emptyList_clearsThePositions() {
            // Arrange: a person who is the CTO.
            User person = User.builder().email("ada@example.com").build();
            person.setId(UUID.randomUUID());
            OrganizationMember member = member(person);
            member.getPositions().add(OrganizationMemberPosition.CTO);

            // Act
            organizationMemberMapper.updateEntity(member, new OrganizationMemberUpdateRequest(List.of()));

            // Assert
            assertTrue(member.getPositions().isEmpty());
        }

        @Test
        @DisplayName("The person, the role, the status and the GitHub login stay as they are")
        void update_keepsTheFieldsOutsideTheRequest() {
            // Arrange: an ADMIN with a GitHub login.
            User person = User.builder().email("ada@example.com").build();
            person.setId(UUID.randomUUID());
            OrganizationMember member = member(person);
            UUID memberId = member.getId();
            member.setRole(OrganizationMemberRole.ADMIN);
            member.setGithubLogin("ada");

            // Act
            organizationMemberMapper.updateEntity(member,
                    new OrganizationMemberUpdateRequest(List.of(OrganizationMemberPosition.CISO)));

            // Assert
            assertEquals(memberId, member.getId());
            assertSame(person, member.getUser());
            assertEquals(OrganizationMemberRole.ADMIN, member.getRole());
            assertEquals(OrganizationMemberStatus.ACTIVE, member.getStatus());
            assertEquals("ada", member.getGithubLogin());
        }
    }
}
