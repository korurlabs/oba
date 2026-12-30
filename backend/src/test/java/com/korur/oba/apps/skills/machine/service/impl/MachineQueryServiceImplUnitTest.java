package com.korur.oba.apps.skills.machine.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.machine.dto.request.MachineQueryRequest;
import com.korur.oba.apps.skills.machine.dto.response.MachineResponse;
import com.korur.oba.apps.skills.machine.entity.Machine;
import com.korur.oba.apps.skills.machine.mapper.MachineMapper;
import com.korur.oba.apps.skills.machine.repository.MachineRepository;
import com.korur.oba.apps.skills.machine.service.MachineUsageQueryService;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.dto.response.SessionCountSummaryResponse;
import com.korur.oba.apps.skills.session.service.SessionCountQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.token.service.ApiTokenQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * The machine list names the kind of each machine's user from the user its one list query already
 * loads, so a person's machine and an agent's machine come back side by side without a lookup per
 * machine.
 */
@ExtendWith(MockitoExtension.class)
class MachineQueryServiceImplUnitTest {

    @Mock
    private MachineRepository machineRepository;
    @Mock
    private ApiTokenQueryService apiTokenQueryService;
    @Mock
    private MachineUsageQueryService machineUsageQueryService;
    @Mock
    private SessionCountQueryService sessionCountQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;

    private MachineQueryServiceImpl machineQueryService;

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        machineQueryService = new MachineQueryServiceImpl(machineRepository, machineUsageQueryService,
                sessionCountQueryService, organizationMemberQueryService,
                new MachineMapper(apiTokenQueryService, skillsUserQueryService), Clock.systemUTC(), new LoggingService());
    }

    @Test
    void getMachines_personAndAgentMachines_namesTheKindOfEachUser() {
        // Arrange: the agent is no longer a member, so the membership query returns only the person.
        Machine personsMachine = machineOf(user(UserKind.HUMAN, "Ada"), "ada-macbook");
        Machine agentsMachine = machineOf(user(UserKind.AGENT, "Scout"), "cloud");
        when(machineRepository.findAll(ArgumentMatchers.<Specification<Machine>>any(), any(Sort.class)))
                .thenReturn(List.of(personsMachine, agentsMachine));
        when(skillsUserQueryService.getMemberStatuses(eq(organizationId), anyCollection()))
                .thenReturn(Map.of(personsMachine.getUser().getId(), OrganizationMemberStatus.ACTIVE));

        // Act
        List<MachineResponse> machines = machineQueryService.getMachines(new SessionReaderInternal(true, Set.of(UUID.randomUUID())),
                organizationId, new MachineQueryRequest());

        // Assert
        assertEquals(2, machines.size());
        assertEquals(personsMachine.getId(), machines.get(0).id());
        assertEquals(UserKind.HUMAN, machines.get(0).userKind());
        assertEquals("Ada", machines.get(0).userDisplayName());
        assertEquals(agentsMachine.getId(), machines.get(1).id());
        assertEquals(UserKind.AGENT, machines.get(1).userKind());
        assertEquals("Scout", machines.get(1).userDisplayName());
        assertEquals(OrganizationMemberStatus.ACTIVE, machines.get(0).memberStatus());
        assertNull(machines.get(1).memberStatus());
        verify(machineRepository).findAll(ArgumentMatchers.<Specification<Machine>>any(), any(Sort.class));
        // Assert: the mapper reads the memberships of the whole list once; the service reads none itself.
        verify(skillsUserQueryService).getMemberStatuses(eq(organizationId), anyCollection());
        verifyNoMoreInteractions(machineRepository, organizationMemberQueryService, skillsUserQueryService);
    }

    private SessionCountSummaryResponse sessions(Machine machine, long count) {
        return new SessionCountSummaryResponse(machine.getId(), count, Instant.now());
    }

    @Nested
    @DisplayName("Listing the organization's machines")
    class GetMachines {

        @Test
        @DisplayName("A member reads the count of own machine and none of a colleague's machine")
        void memberReader_countsOnlyOwnMachine() {
            // Arrange
            User me = user(UserKind.HUMAN, "Ada");
            User colleague = user(UserKind.HUMAN, "Bob");
            Machine mine = machineOf(me, "mine");
            Machine theirs = machineOf(colleague, "theirs");
            when(machineRepository.findAll(ArgumentMatchers.<Specification<Machine>>any(), any(Sort.class)))
                    .thenReturn(List.of(mine, theirs));
            when(sessionCountQueryService.countByMachines(any(), any()))
                    .thenReturn(Map.of(mine.getId(), sessions(mine, 3), theirs.getId(), sessions(theirs, 5)));

            // Act
            List<MachineResponse> machines = machineQueryService.getMachines(
                    new SessionReaderInternal(false, Set.of(me.getId())), organizationId, new MachineQueryRequest());

            // Assert
            assertEquals(2, machines.size());
            assertEquals(3L, machines.get(0).sessionCount());
            assertNull(machines.get(1).sessionCount());
        }

        @Test
        @DisplayName("A member reads 0 for an own machine that recorded no session")
        void memberReaderOwnMachineWithoutSessions_countsZero() {
            // Arrange
            User me = user(UserKind.HUMAN, "Ada");
            Machine mine = machineOf(me, "mine");
            when(machineRepository.findAll(ArgumentMatchers.<Specification<Machine>>any(), any(Sort.class)))
                    .thenReturn(List.of(mine));
            when(sessionCountQueryService.countByMachines(any(), any())).thenReturn(Map.of());

            // Act
            List<MachineResponse> machines = machineQueryService.getMachines(
                    new SessionReaderInternal(false, Set.of(me.getId())), organizationId, new MachineQueryRequest());

            // Assert
            assertEquals(0L, machines.get(0).sessionCount());
        }

        @Test
        @DisplayName("A member reads the count of the machine of an agent they own")
        void memberReaderOwnedAgentMachine_countsIt() {
            // Arrange
            User me = user(UserKind.HUMAN, "Ada");
            User ownedAgent = user(UserKind.AGENT, "Scout");
            User foreignAgent = user(UserKind.AGENT, "Other");
            Machine owned = machineOf(ownedAgent, "cloud");
            Machine foreign = machineOf(foreignAgent, "cloud2");
            when(machineRepository.findAll(ArgumentMatchers.<Specification<Machine>>any(), any(Sort.class)))
                    .thenReturn(List.of(owned, foreign));
            when(sessionCountQueryService.countByMachines(any(), any()))
                    .thenReturn(Map.of(owned.getId(), sessions(owned, 2), foreign.getId(), sessions(foreign, 4)));

            // Act
            List<MachineResponse> machines = machineQueryService.getMachines(
                    new SessionReaderInternal(false, Set.of(me.getId(), ownedAgent.getId())), organizationId,
                    new MachineQueryRequest());

            // Assert
            assertEquals(2L, machines.get(0).sessionCount());
            assertNull(machines.get(1).sessionCount());
        }

        @Test
        @DisplayName("A reader of every session reads the count of every machine, 0 where none")
        void readsEverySession_countsEveryMachine() {
            // Arrange
            Machine withSessions = machineOf(user(UserKind.HUMAN, "Bob"), "bobs");
            Machine without = machineOf(user(UserKind.HUMAN, "Eve"), "eves");
            when(machineRepository.findAll(ArgumentMatchers.<Specification<Machine>>any(), any(Sort.class)))
                    .thenReturn(List.of(withSessions, without));
            when(sessionCountQueryService.countByMachines(any(), any()))
                    .thenReturn(Map.of(withSessions.getId(), sessions(withSessions, 7)));

            // Act
            List<MachineResponse> machines = machineQueryService.getMachines(
                    new SessionReaderInternal(true, Set.of(UUID.randomUUID())), organizationId, new MachineQueryRequest());

            // Assert
            assertEquals(7L, machines.get(0).sessionCount());
            assertEquals(0L, machines.get(1).sessionCount());
        }
    }

    @Nested
    @DisplayName("Reading one machine")
    class GetMachine {

        @Test
        @DisplayName("A member reads no count on the detail of a colleague's machine")
        void memberReaderColleaguesMachine_countIsNull() {
            // Arrange
            Machine theirs = machineOf(user(UserKind.HUMAN, "Bob"), "theirs");
            when(machineRepository.findByIdAndOrganizationId(theirs.getId(), organizationId))
                    .thenReturn(Optional.of(theirs));
            when(sessionCountQueryService.countByMachines(organizationId, List.of(theirs.getId())))
                    .thenReturn(Map.of(theirs.getId(), sessions(theirs, 5)));

            // Act
            MachineResponse machine = machineQueryService.getMachine(
                    new SessionReaderInternal(false, Set.of(UUID.randomUUID())), organizationId, theirs.getId());

            // Assert
            assertNull(machine.sessionCount());
        }

        @Test
        @DisplayName("A member reads the count on the detail of an own machine")
        void memberReaderOwnMachine_countsIt() {
            // Arrange
            User me = user(UserKind.HUMAN, "Ada");
            Machine mine = machineOf(me, "mine");
            when(machineRepository.findByIdAndOrganizationId(mine.getId(), organizationId)).thenReturn(Optional.of(mine));
            when(sessionCountQueryService.countByMachines(organizationId, List.of(mine.getId())))
                    .thenReturn(Map.of(mine.getId(), sessions(mine, 4)));

            // Act
            MachineResponse machine = machineQueryService.getMachine(
                    new SessionReaderInternal(false, Set.of(me.getId())), organizationId, mine.getId());

            // Assert
            assertEquals(4L, machine.sessionCount());
        }

        @Test
        @DisplayName("A reader of every session reads the count on the detail of a colleague's machine")
        void readsEverySession_countsAColleaguesMachine() {
            // Arrange
            Machine theirs = machineOf(user(UserKind.HUMAN, "Bob"), "theirs");
            when(machineRepository.findByIdAndOrganizationId(theirs.getId(), organizationId))
                    .thenReturn(Optional.of(theirs));
            when(sessionCountQueryService.countByMachines(organizationId, List.of(theirs.getId())))
                    .thenReturn(Map.of(theirs.getId(), sessions(theirs, 4)));

            // Act
            MachineResponse machine = machineQueryService.getMachine(
                    new SessionReaderInternal(true, Set.of(UUID.randomUUID())), organizationId, theirs.getId());

            // Assert
            assertEquals(4L, machine.sessionCount());
        }
    }

    private Machine machineOf(User owner, String machineName) {
        Machine machine = Machine.builder().organizationId(organizationId).user(owner).machineName(machineName).build();
        machine.setId(UUID.randomUUID());
        return machine;
    }

    private static User user(UserKind kind, String firstName) {
        return User.builder()
                .id(UUID.randomUUID())
                .email(firstName.toLowerCase() + "@example.com")
                .kind(kind)
                .profile(UserProfile.builder().firstName(firstName).build())
                .build();
    }
}
