package com.korur.oba.apps.kaya.duty.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.duty.constant.service.DutyServiceLogConstant;
import com.korur.oba.apps.kaya.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.kaya.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.mapper.DutyMapper;
import com.korur.oba.apps.kaya.duty.repository.DutyRepository;
import com.korur.oba.apps.kaya.duty.validator.DutyValidator;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Proves that a duty is created or changed only after every check, that the caller becomes its approver and that the log
 * of a change keeps the previous one.
 *
 * Bigger picture:
 * The checks themselves and the copied fields have their own tests; this one covers how the service joins them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Creating and changing duties")
class DutyServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();
    private final UUID previousApproverUserId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();
    private final DutyUpdateRequest request = new DutyUpdateRequest("Changed duty", "Changed goal", "workflow", 1,
            UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "06:30", 4);

    // The duty as stored, and as the save returns it with its version raised.
    private final Duty storedDuty = Duty.builder().id(dutyId).approverUserId(previousApproverUserId).version(4).build();
    private final Duty savedDuty = Duty.builder().id(dutyId).version(5).build();

    @Mock
    private DutyRepository dutyRepository;

    @Mock
    private DutyValidator dutyValidator;

    @Mock
    private DutyMapper dutyMapper;

    @Mock
    private AgentValidator agentValidator;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyServiceImpl dutyService;

    // The organization has the duty, and it can be saved.
    private void aDutyThatCanBeSaved() {
        when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenReturn(storedDuty);
        when(dutyRepository.saveAndFlush(storedDuty)).thenReturn(savedDuty);
    }

    @Nested
    @DisplayName("Creating a duty for the organization")
    class CreateDuty {

        private final DutyCreateRequest createRequest = new DutyCreateRequest("New duty", "New goal", "workflow", 1,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "06:30");

        // The duty as built from the request, still without an approver, and as the save returns it with its id.
        private final Duty newDuty = Duty.builder().organizationId(organizationId).build();
        private final Duty createdDuty = Duty.builder().id(UUID.randomUUID()).build();

        // The duty of the request can be built and saved.
        private void aDutyThatCanBeStored() {
            when(dutyMapper.toEntity(organizationId, createRequest)).thenReturn(newDuty);
            when(dutyRepository.saveAndFlush(newDuty)).thenReturn(createdDuty);
        }

        @Test
        @DisplayName("The chosen agent, person and repository are checked for the organization")
        void allowedDuty_checksItsReferencesForTheOrganization() {
            // Arrange: the duty can be stored.
            aDutyThatCanBeStored();

            // Act: the duty is created.
            dutyService.createDuty(user, organizationId, createRequest);

            // Assert: each check got the organization and the chosen id.
            verify(dutyValidator).ensureAgentUsable(organizationId, createRequest.agentUserId());
            verify(dutyValidator).ensureNamedUserUsable(organizationId, createRequest.namedUserId());
            verify(dutyValidator).ensureRepositoryUsable(organizationId, createRequest.repositoryId());
        }

        @Test
        @DisplayName("The person who creates a duty becomes its approver")
        void allowedDuty_makesTheCallerTheApprover() {
            // Arrange: the built duty names no approver.
            aDutyThatCanBeStored();

            // Act: the duty is created.
            dutyService.createDuty(user, organizationId, createRequest);

            // Assert: the duty handed to the save names the caller.
            assertThat(newDuty.getApproverUserId()).isEqualTo(user.getId());
        }

        @Test
        @DisplayName("The new duty is shown as it was saved")
        void allowedDuty_isShownAsSaved() {
            // Arrange: the saved duty has its own description.
            aDutyThatCanBeStored();
            DutyDetailResponse describedDuty = DutyDetailResponse.builder().id(createdDuty.getId()).build();
            when(dutyMapper.toDetailResponse(createdDuty)).thenReturn(describedDuty);

            // Act: the duty is created.
            DutyDetailResponse dutyDetail = dutyService.createDuty(user, organizationId, createRequest);

            // Assert: the caller sees the saved duty.
            assertThat(dutyDetail).isSameAs(describedDuty);
        }

        @Test
        @DisplayName("An agent is refused before anything is checked or stored")
        void agentCaller_isRefusedBeforeAnyCheck() {
            // Arrange: the caller is an agent, which may not manage duties.
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_DUTY_MANAGE);

            // Act and Assert: the agent gets the refusal, and nothing was checked, built or stored.
            assertThatThrownBy(() -> dutyService.createDuty(user, organizationId, createRequest)).isSameAs(refusal);
            verifyNoInteractions(dutyValidator, dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A duty for an agent that cannot do its runs stores nothing")
        void unusableAgent_storesNothing() {
            // Arrange: the chosen agent cannot be used.
            ValidationException refusal = new ValidationException(ExceptionDomainKayaError.VAL_DUTY_AGENT_NOT_ACTIVE);
            doThrow(refusal).when(dutyValidator).ensureAgentUsable(organizationId, createRequest.agentUserId());

            // Act and Assert: the refusal reaches the caller, and no duty was built or stored.
            assertThatThrownBy(() -> dutyService.createDuty(user, organizationId, createRequest)).isSameAs(refusal);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A duty naming a person who cannot act on it stores nothing")
        void unusableNamedUser_storesNothing() {
            // Arrange: the named person cannot be used.
            ValidationException refusal = new ValidationException(ExceptionDomainKayaError.VAL_DUTY_NAMED_USER_NOT_ACTIVE_PERSON);
            doThrow(refusal).when(dutyValidator).ensureNamedUserUsable(organizationId, createRequest.namedUserId());

            // Act and Assert: the refusal reaches the caller, and no duty was built or stored.
            assertThatThrownBy(() -> dutyService.createDuty(user, organizationId, createRequest)).isSameAs(refusal);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A duty for a repository the organization does not have stores nothing")
        void unknownRepository_storesNothing() {
            // Arrange: the organization has no such repository.
            NotFoundException refusal = new NotFoundException(ExceptionDomainKayaError.NOT_RESOURCE_FOUND);
            doThrow(refusal).when(dutyValidator).ensureRepositoryUsable(organizationId, createRequest.repositoryId());

            // Act and Assert: the refusal reaches the caller, and no duty was built or stored.
            assertThatThrownBy(() -> dutyService.createDuty(user, organizationId, createRequest)).isSameAs(refusal);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }
    }

    @Nested
    @DisplayName("Changing one duty of the organization")
    class UpdateDuty {

        @Test
        @DisplayName("The change is copied onto the duty, and the duty is shown as it was saved")
        void allowedChange_isSavedAndShownAsSaved() {
            // Arrange: the saved duty has its own description.
            aDutyThatCanBeSaved();
            DutyDetailResponse describedDuty = DutyDetailResponse.builder().id(dutyId).build();
            when(dutyMapper.toDetailResponse(savedDuty)).thenReturn(describedDuty);

            // Act: the duty is changed.
            DutyDetailResponse dutyDetail = dutyService.updateDuty(user, organizationId, dutyId, request);

            // Assert: the request was copied, and the caller sees the saved duty.
            verify(dutyMapper).updateEntity(storedDuty, request);
            assertThat(dutyDetail).isSameAs(describedDuty);
        }

        @Test
        @DisplayName("The person who changes a duty becomes its approver")
        void allowedChange_makesTheCallerTheApprover() {
            // Arrange: someone else approved the duty.
            aDutyThatCanBeSaved();

            // Act: the duty is changed.
            dutyService.updateDuty(user, organizationId, dutyId, request);

            // Assert: the duty handed to the save names the caller.
            assertThat(storedDuty.getApproverUserId()).isEqualTo(user.getId());
        }

        @Test
        @DisplayName("One info line keeps the previous approver and both versions, and nothing else")
        void allowedChange_logsThePreviousApproverAndBothVersions() {
            // Arrange: someone else approved the duty at version 4, and the save raises it to 5.
            aDutyThatCanBeSaved();

            // Act: the duty is changed.
            dutyService.updateDuty(user, organizationId, dutyId, request);

            // Assert: the line holds exactly these four values, and there is no second one.
            verify(loggingService).info(any(), eq(LogLayer.SERVICE), eq(DutyServiceLogConstant.DUTY_SAVED),
                    eq(dutyId), eq(previousApproverUserId), eq(4L), eq(5L));
            verify(loggingService, times(1)).info(any(), any(), any(), any(Object[].class));
        }

        @Test
        @DisplayName("An agent is refused before any duty is looked up")
        void agentCaller_isRefusedBeforeTheLookup() {
            // Arrange: the caller is an agent, which may not manage duties.
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_DUTY_MANAGE);

            // Act and Assert: the agent gets the refusal, and nothing was looked up or stored.
            assertThatThrownBy(() -> dutyService.updateDuty(user, organizationId, dutyId, request)).isSameAs(refusal);
            verifyNoInteractions(dutyValidator, dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A change based on an older version stores nothing")
        void olderVersion_storesNothing() {
            // Arrange: the duty was saved after the client read it.
            ConflictException refusal = new ConflictException(ExceptionDomainKayaError.STA_DUTY_VERSION_OUTDATED);
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenReturn(storedDuty);
            doThrow(refusal).when(dutyValidator).ensureVersion(storedDuty, request.version());

            // Act and Assert: the refusal reaches the caller, and the duty was neither changed nor stored.
            assertThatThrownBy(() -> dutyService.updateDuty(user, organizationId, dutyId, request)).isSameAs(refusal);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A change to an agent, person or repository the duty cannot use stores nothing")
        void refusedReference_storesNothing() {
            // Arrange: the new agent cannot be used.
            ValidationException refusal = new ValidationException(ExceptionDomainKayaError.VAL_DUTY_AGENT_NOT_ACTIVE);
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenReturn(storedDuty);
            doThrow(refusal).when(dutyValidator).ensureChangedReferencesUsable(storedDuty, request);

            // Act and Assert: the refusal reaches the caller, and the duty was neither changed nor stored.
            assertThatThrownBy(() -> dutyService.updateDuty(user, organizationId, dutyId, request)).isSameAs(refusal);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }
    }
}
