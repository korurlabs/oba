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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.duty.dto.request.DutyQueryRequest;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.dto.response.DutyListResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.duty.mapper.DutyMapper;
import com.korur.oba.apps.kaya.duty.repository.DutyRepository;
import com.korur.oba.apps.kaya.duty.validator.DutyValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Proves that a duty is shown only after the check that the organization has it, that a page of duties keeps the paging
 * of what is stored, that an agent is refused before anything is read, that another Kaya domain finds, loads or locks
 * only a duty of its organization, and that the due list asks for the active duties of the given day.
 *
 * Bigger picture:
 * The checks themselves and the shape of the answer have their own tests; this one covers how the service joins them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading duties")
class DutyQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();

    @Mock
    private DutyRepository dutyRepository;

    @Mock
    private SortResolver sortResolver;

    @Mock
    private DutyValidator dutyValidator;

    @Mock
    private DutyMapper dutyMapper;

    @Mock
    private AgentValidator agentValidator;

    // Takes the start and end logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyQueryServiceImpl dutyQueryService;

    @Nested
    @DisplayName("Reading one duty of the organization")
    class GetDuty {

        @Test
        @DisplayName("A duty of the organization is shown as the mapper describes it")
        void dutyOfTheOrganization_isShown() {
            // Arrange: the organization has the duty.
            Duty duty = Duty.builder().id(dutyId).organizationId(organizationId).build();
            DutyDetailResponse describedDuty = DutyDetailResponse.builder().id(dutyId).build();
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenReturn(duty);
            when(dutyMapper.toDetailResponse(duty)).thenReturn(describedDuty);

            // Act: the duty is read.
            DutyDetailResponse dutyDetail = dutyQueryService.getDuty(user, organizationId, dutyId);

            // Assert: the reader gets that description.
            assertThat(dutyDetail).isSameAs(describedDuty);
        }

        @Test
        @DisplayName("A refused duty is never shown, and no name is looked up for it")
        void refusedDuty_isNeverMapped() {
            // Arrange: the organization does not have the duty.
            NotFoundException refusal = new NotFoundException(ExceptionDomainKayaError.NOT_DUTY_FOUND);
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenThrow(refusal);

            // Act and Assert: the refusal reaches the reader unchanged.
            assertThatThrownBy(() -> dutyQueryService.getDuty(user, organizationId, dutyId)).isSameAs(refusal);
            // Nothing was mapped, so no name was read either.
            verifyNoInteractions(dutyMapper);
        }

        @Test
        @DisplayName("An agent is refused before any duty is looked up")
        void agentCaller_isRefusedBeforeTheLookup() {
            // Arrange: the caller is an agent, which may not manage duties.
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_DUTY_MANAGE);

            // Act and Assert: the agent gets the refusal.
            assertThatThrownBy(() -> dutyQueryService.getDuty(user, organizationId, dutyId)).isSameAs(refusal);
            // No duty was looked up and nothing was mapped.
            verifyNoInteractions(dutyValidator, dutyMapper);
        }
    }

    @Nested
    @DisplayName("Listing the duties of the organization")
    class ListDuties {

        private final DutyQueryRequest request = new DutyQueryRequest();

        @Test
        @DisplayName("A page holds the rows of the stored duties, with the paging and the total of the stored page")
        void storedPage_isShownWithItsPagingAndTotal() {
            // Arrange
            // The second page of two, out of five duties of the organization.
            Pageable pageable = PageRequest.of(1, 2);
            List<Duty> duties = List.of(Duty.builder().id(dutyId).organizationId(organizationId).build());
            when(sortResolver.toPageable(request)).thenReturn(pageable);
            when(dutyRepository.findByOrganizationId(organizationId, pageable))
                    .thenReturn(new PageImpl<>(duties, pageable, 5));
            // The mapper describes them for that organization.
            List<DutyListResponse> describedDuties = List.of(DutyListResponse.builder().id(dutyId).build());
            when(dutyMapper.toListResponses(organizationId, duties)).thenReturn(describedDuties);

            // Act: the duties are listed.
            Page<DutyListResponse> page = dutyQueryService.listDuties(user, organizationId, request);

            // Assert: the rows are those of the mapper, on the stored page.
            assertThat(page.getContent()).isEqualTo(describedDuties);
            assertThat(page.getTotalElements()).isEqualTo(5);
            assertThat(page.getPageable()).isEqualTo(pageable);
        }

        @Test
        @DisplayName("An agent is refused before any duty is read")
        void agentCaller_isRefusedBeforeAnyRead() {
            // Arrange: the caller is an agent, which may not manage duties.
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_DUTY_MANAGE);

            // Act and Assert: the agent gets the refusal.
            assertThatThrownBy(() -> dutyQueryService.listDuties(user, organizationId, request)).isSameAs(refusal);
            // Nothing was paged, read or mapped.
            verifyNoInteractions(dutyRepository, sortResolver, dutyMapper);
        }
    }

    @Nested
    @DisplayName("Finding a duty for another Kaya domain")
    class FindDuty {

        @Test
        @DisplayName("A duty of the organization is answered")
        void dutyOfTheOrganization_isAnswered() {
            // Arrange: the organization has the duty.
            Duty duty = Duty.builder().id(dutyId).organizationId(organizationId).build();
            when(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).thenReturn(Optional.of(duty));

            // Act: the duty is looked for.
            Optional<Duty> found = dutyQueryService.findDuty(organizationId, dutyId);

            // Assert: it is that duty.
            assertThat(found).containsSame(duty);
        }

        @Test
        @DisplayName("Another organization or an unknown id gets an empty answer, not an exception")
        void anotherOrganizationOrUnknownId_isEmpty() {
            // Arrange: only the own organization has the duty.
            lenient().when(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId))
                    .thenReturn(Optional.of(Duty.builder().id(dutyId).organizationId(organizationId).build()));

            // Act: another organization asks for it, and the own one asks for an unknown id.
            Optional<Duty> foreign = dutyQueryService.findDuty(UUID.randomUUID(), dutyId);
            Optional<Duty> unknown = dutyQueryService.findDuty(organizationId, UUID.randomUUID());

            // Assert: neither finds a duty.
            assertThat(foreign).isEmpty();
            assertThat(unknown).isEmpty();
        }
    }

    @Nested
    @DisplayName("Loading a duty that another Kaya domain requires")
    class GetEntityById {

        @Test
        @DisplayName("A duty of the organization is answered as it is stored")
        void dutyOfTheOrganization_isAnswered() {
            // Arrange: the organization has the duty.
            Duty duty = Duty.builder().id(dutyId).organizationId(organizationId).build();
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenReturn(duty);

            // Act: the duty is loaded.
            Duty loadedDuty = dutyQueryService.getEntityById(organizationId, dutyId);

            // Assert: it is that duty.
            assertThat(loadedDuty).isSameAs(duty);
        }

        @Test
        @DisplayName("A duty that the organization does not have is refused")
        void dutyNotFound_isRefused() {
            // Arrange: the organization does not have the duty.
            NotFoundException refusal = new NotFoundException(ExceptionDomainKayaError.NOT_DUTY_FOUND);
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenThrow(refusal);

            // Act and Assert: the refusal reaches the caller unchanged.
            assertThatThrownBy(() -> dutyQueryService.getEntityById(organizationId, dutyId)).isSameAs(refusal);
        }
    }

    @Nested
    @DisplayName("Locking a duty for another Kaya domain")
    class LockDuty {

        @Test
        @DisplayName("A locked row of the organization answers true")
        void lockedRow_isTrue() {
            // Arrange: the organization has a row to lock.
            when(dutyRepository.lockByIdAndOrganizationId(dutyId, organizationId)).thenReturn(Optional.of(dutyId));

            // Act: the duty is locked.
            boolean locked = dutyQueryService.lockDuty(organizationId, dutyId);

            // Assert: the caller is told the duty is locked.
            assertThat(locked).isTrue();
        }

        @Test
        @DisplayName("No row of that id in the organization answers false")
        void noRow_isFalse() {
            // Arrange: the organization has no such row.
            when(dutyRepository.lockByIdAndOrganizationId(dutyId, organizationId)).thenReturn(Optional.empty());

            // Act: the duty is locked.
            boolean locked = dutyQueryService.lockDuty(organizationId, dutyId);

            // Assert: the caller is told there is no such duty.
            assertThat(locked).isFalse();
        }
    }

    @Nested
    @DisplayName("Listing the due duties of all organizations for a job")
    class ListActiveDutiesDueBy {

        @Test
        @DisplayName("The active duties due by the day are answered as they are stored")
        void dueDuties_areAnsweredAsStored() {
            // Arrange: two organizations each have an active duty that is due.
            LocalDate day = LocalDate.parse("2026-11-30");
            List<Duty> storedDuties = List.of(Duty.builder().id(dutyId).organizationId(organizationId).build(),
                    Duty.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID()).build());
            when(dutyRepository.findAllByStatusAndDueFromLessThanEqualOrderByIdAsc(DutyStatus.ACTIVE, day))
                    .thenReturn(storedDuties);

            // Act: the job lists the due duties.
            List<Duty> dueDuties = dutyQueryService.listActiveDutiesDueBy(day);

            // Assert: the job gets both, in the stored order.
            assertThat(dueDuties).isEqualTo(storedDuties);
        }
    }
}
