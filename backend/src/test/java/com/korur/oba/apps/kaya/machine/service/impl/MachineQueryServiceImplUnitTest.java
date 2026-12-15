package com.korur.oba.apps.kaya.machine.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.machine.dto.request.MachineQueryRequest;
import com.korur.oba.apps.kaya.machine.dto.response.MachineResponse;
import com.korur.oba.apps.kaya.machine.entity.Machine;
import com.korur.oba.apps.kaya.machine.mapper.MachineMapperImpl;
import com.korur.oba.apps.kaya.machine.repository.MachineRepository;
import com.korur.oba.apps.kaya.machine.service.MachineUsageQueryService;
import com.korur.oba.apps.kaya.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.kaya.session.service.SessionCountQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.token.service.ApiTokenQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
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

    private MachineQueryServiceImpl machineQueryService;

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        machineQueryService = new MachineQueryServiceImpl(machineRepository, apiTokenQueryService,
                machineUsageQueryService, sessionCountQueryService, organizationMemberQueryService,
                new MachineMapperImpl(), Clock.systemUTC(), new LoggingService());
    }

    @Test
    void getMachines_personAndAgentMachines_namesTheKindOfEachUser() {
        // Arrange
        Machine personsMachine = machineOf(user(UserKind.HUMAN, "Ada"), "ada-macbook");
        Machine agentsMachine = machineOf(user(UserKind.AGENT, "Scout"), "cloud");
        when(machineRepository.findAll(ArgumentMatchers.<Specification<Machine>>any(), any(Sort.class)))
                .thenReturn(List.of(personsMachine, agentsMachine));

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
        verify(machineRepository).findAll(ArgumentMatchers.<Specification<Machine>>any(), any(Sort.class));
        verifyNoMoreInteractions(machineRepository, organizationMemberQueryService);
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
