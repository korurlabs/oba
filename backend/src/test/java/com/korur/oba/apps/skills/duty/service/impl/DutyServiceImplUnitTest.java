package com.korur.oba.apps.skills.duty.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.duty.constant.service.DutyServiceLogConstant;
import com.korur.oba.apps.skills.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyStartRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.skills.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.mapper.DutyMapper;
import com.korur.oba.apps.skills.duty.repository.DutyRepository;
import com.korur.oba.apps.skills.duty.validator.DutyValidator;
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
 * Proves that a duty is created, changed or started only after every check, that the caller becomes its approver, that a
 * start records from which day the duty is due, that a stop needs no check of its references and ends the open run,
 * that the log keeps what a start or stop replaced, that settling a day tells whether this call settled it, and that
 * clearing the checked days answers how many duties had one.
 *
 * Bigger picture:
 * The checks themselves and the copied fields have their own tests; this one covers how the service joins them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Creating, changing, starting, stopping and settling duties")
class DutyServiceImplUnitTest {

    // The moment of the fixed clock, before the start time of the stored duty.
    private static final Instant NOW = Instant.parse("2026-11-30T05:00:00Z");
    private static final LocalTime START_TIME = LocalTime.of(6, 30);

    private final UUID organizationId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();
    private final UUID previousApproverUserId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();
    private final DutyUpdateRequest request = new DutyUpdateRequest("Changed duty", "Changed goal", "workflow", 1, 5,
            UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "06:30", 4);

    // The duty as stored, and as the save returns it with its version raised.
    private final Duty storedDuty = Duty.builder().id(dutyId).approverUserId(previousApproverUserId).version(4)
            .startTime(START_TIME).build();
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
    private AgentRunService agentRunService;

    @Mock
    private LoggingService loggingService;

    private DutyServiceImpl dutyService;

    @BeforeEach
    void setUp() {
        dutyService = aServiceAt(NOW);
    }

    // The service with a UTC clock that stands still at the given moment.
    private DutyServiceImpl aServiceAt(Instant moment) {
        return new DutyServiceImpl(dutyRepository, dutyValidator, dutyMapper, agentValidator, agentRunService,
                Clock.fixed(moment, ZoneOffset.UTC), loggingService);
    }

    // The organization has the duty, and it can be saved.
    private void aDutyThatCanBeSaved() {
        when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenReturn(storedDuty);
        when(dutyRepository.saveAndFlush(storedDuty)).thenReturn(savedDuty);
    }

    @Nested
    @DisplayName("Creating a duty for the organization")
    class CreateDuty {

        private final DutyCreateRequest createRequest = new DutyCreateRequest("New duty", "New goal", "workflow", 1, 4,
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
                    .ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);

            // Act and Assert: the agent gets the refusal, and nothing was checked, built or stored.
            assertThatThrownBy(() -> dutyService.createDuty(user, organizationId, createRequest)).isSameAs(refusal);
            verifyNoInteractions(dutyValidator, dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A duty for an agent that cannot do its runs stores nothing")
        void unusableAgent_storesNothing() {
            // Arrange: the chosen agent cannot be used.
            ValidationException refusal = new ValidationException(ExceptionDomainSkillsError.VAL_DUTY_AGENT_NOT_ACTIVE);
            doThrow(refusal).when(dutyValidator).ensureAgentUsable(organizationId, createRequest.agentUserId());

            // Act and Assert: the refusal reaches the caller, and no duty was built or stored.
            assertThatThrownBy(() -> dutyService.createDuty(user, organizationId, createRequest)).isSameAs(refusal);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A duty naming a person who cannot act on it stores nothing")
        void unusableNamedUser_storesNothing() {
            // Arrange: the named person cannot be used.
            ValidationException refusal = new ValidationException(ExceptionDomainSkillsError.VAL_DUTY_NAMED_USER_NOT_ACTIVE_PERSON);
            doThrow(refusal).when(dutyValidator).ensureNamedUserUsable(organizationId, createRequest.namedUserId());

            // Act and Assert: the refusal reaches the caller, and no duty was built or stored.
            assertThatThrownBy(() -> dutyService.createDuty(user, organizationId, createRequest)).isSameAs(refusal);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A duty for a repository the organization does not have stores nothing")
        void unknownRepository_storesNothing() {
            // Arrange: the organization has no such repository.
            NotFoundException refusal = new NotFoundException(ExceptionDomainSkillsError.NOT_RESOURCE_FOUND);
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
        @DisplayName("An agent is refused before any duty is looked up")
        void agentCaller_isRefusedBeforeTheLookup() {
            // Arrange: the caller is an agent, which may not manage duties.
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);

            // Act and Assert: the agent gets the refusal, and nothing was looked up or stored.
            assertThatThrownBy(() -> dutyService.updateDuty(user, organizationId, dutyId, request)).isSameAs(refusal);
            verifyNoInteractions(dutyValidator, dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A change based on an older version stores nothing")
        void olderVersion_storesNothing() {
            // Arrange: the duty was saved after the client read it.
            ConflictException refusal = new ConflictException(ExceptionDomainSkillsError.STA_DUTY_VERSION_OUTDATED);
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
            ValidationException refusal = new ValidationException(ExceptionDomainSkillsError.VAL_DUTY_AGENT_NOT_ACTIVE);
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenReturn(storedDuty);
            doThrow(refusal).when(dutyValidator).ensureChangedReferencesUsable(storedDuty, request);

            // Act and Assert: the refusal reaches the caller, and the duty was neither changed nor stored.
            assertThatThrownBy(() -> dutyService.updateDuty(user, organizationId, dutyId, request)).isSameAs(refusal);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }
    }

    @Nested
    @DisplayName("Starting one duty of the organization")
    class StartDuty {

        private final DutyStartRequest startRequest = new DutyStartRequest(4);

        // The organization has the duty in this status, and the locking read returns it.
        private void aLockedDuty(DutyStatus status) {
            storedDuty.setStatus(status);
            storedDuty.setOrganizationId(organizationId);
            storedDuty.setAgentUserId(UUID.randomUUID());
            storedDuty.setNamedUserId(UUID.randomUUID());
            storedDuty.setRepositoryId(UUID.randomUUID());
            when(dutyValidator.ensureDutyExistsForUpdate(organizationId, dutyId)).thenReturn(storedDuty);
        }

        // The locked duty can be saved.
        private void aLockedDutyThatCanBeSaved(DutyStatus status) {
            aLockedDuty(status);
            when(dutyRepository.saveAndFlush(storedDuty)).thenReturn(savedDuty);
        }

        // The start of the stopped duty answers with the refusal, and the duty is neither changed nor stored.
        private void assertStartRefusedWithoutAChange(RuntimeException refusal) {
            assertThatThrownBy(() -> dutyService.startDuty(user, organizationId, dutyId, startRequest)).isSameAs(refusal);
            assertThat(storedDuty.getStatus()).isEqualTo(DutyStatus.STOPPED);
            assertThat(storedDuty.getApproverUserId()).isEqualTo(previousApproverUserId);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }

        @ParameterizedTest
        @EnumSource(value = DutyStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
        @DisplayName("A stopped or paused duty becomes active, with the person who starts it as its approver")
        void inactiveDuty_becomesActiveWithTheCallerAsApprover(DutyStatus status) {
            // Arrange: someone else approved the duty, which is not active.
            aLockedDutyThatCanBeSaved(status);

            // Act: the duty is started.
            dutyService.startDuty(user, organizationId, dutyId, startRequest);

            // Assert: the saved duty is active and names the caller.
            verify(dutyRepository).saveAndFlush(storedDuty);
            assertThat(storedDuty.getStatus()).isEqualTo(DutyStatus.ACTIVE);
            assertThat(storedDuty.getApproverUserId()).isEqualTo(user.getId());
        }

        @Test
        @DisplayName("The version, then the duty's own agent, person and repository are checked before the save")
        void inactiveDuty_checksItsOwnReferencesBeforeTheSave() {
            // Arrange: the duty is stopped.
            aLockedDutyThatCanBeSaved(DutyStatus.STOPPED);

            // Act: the duty is started.
            dutyService.startDuty(user, organizationId, dutyId, startRequest);

            // Assert: the lookup comes first, and each check gets the organization and the id the duty holds.
            InOrder steps = inOrder(dutyValidator, dutyRepository);
            steps.verify(dutyValidator).ensureDutyExistsForUpdate(organizationId, dutyId);
            steps.verify(dutyValidator).ensureVersion(storedDuty, 4);
            steps.verify(dutyValidator).ensureAgentUsable(organizationId, storedDuty.getAgentUserId());
            steps.verify(dutyValidator).ensureNamedUserUsable(organizationId, storedDuty.getNamedUserId());
            steps.verify(dutyValidator).ensureRepositoryUsable(organizationId, storedDuty.getRepositoryId());
            steps.verify(dutyRepository).saveAndFlush(storedDuty);
        }

        @Test
        @DisplayName("The started duty is shown as it was saved")
        void startedDuty_isShownAsSaved() {
            // Arrange: the saved duty has its own description.
            aLockedDutyThatCanBeSaved(DutyStatus.STOPPED);
            DutyDetailResponse describedDuty = DutyDetailResponse.builder().id(dutyId).build();
            when(dutyMapper.toDetailResponse(savedDuty)).thenReturn(describedDuty);

            // Act: the duty is started.
            DutyDetailResponse dutyDetail = dutyService.startDuty(user, organizationId, dutyId, startRequest);

            // Assert: the caller sees the saved duty.
            assertThat(dutyDetail).isSameAs(describedDuty);
        }

        // The row names only the last approver and a duty has no history, so once a start replaces the approver,
        // this info line is the only record that names who approved the duty before.
        @Test
        @DisplayName("One info line keeps the previous approver and both versions, and nothing else")
        void startedDuty_logsThePreviousApproverAndBothVersions() {
            // Arrange: someone else approved the duty at version 4, and the save raises it to 5.
            aLockedDutyThatCanBeSaved(DutyStatus.STOPPED);

            // Act: the duty is started.
            dutyService.startDuty(user, organizationId, dutyId, startRequest);

            // Assert: the line holds exactly these four values, and there is no second one.
            verify(loggingService).info(any(), eq(LogLayer.SERVICE), eq(DutyServiceLogConstant.DUTY_START_SAVED),
                    eq(dutyId), eq(previousApproverUserId), eq(4L), eq(5L));
            verify(loggingService, times(1)).info(any(), any(), any(), any(Object[].class));
        }

        @Test
        @DisplayName("An active duty keeps its approver, and its references are not checked again")
        void activeDuty_keepsItsApproverWithoutReferenceChecks() {
            // Arrange: the duty is already active.
            aLockedDutyThatCanBeSaved(DutyStatus.ACTIVE);

            // Act: the duty is started again.
            dutyService.startDuty(user, organizationId, dutyId, startRequest);

            // Assert: only the lookup and the version are checked, and the duty stays as it was.
            verify(dutyValidator).ensureDutyExistsForUpdate(organizationId, dutyId);
            verify(dutyValidator).ensureVersion(storedDuty, 4);
            verifyNoMoreInteractions(dutyValidator);
            assertThat(storedDuty.getStatus()).isEqualTo(DutyStatus.ACTIVE);
            assertThat(storedDuty.getApproverUserId()).isEqualTo(previousApproverUserId);
        }

        @Test
        @DisplayName("An agent is refused before any duty is looked up")
        void agentCaller_isRefusedBeforeTheLookup() {
            // Arrange: the caller is an agent, which may not manage duties.
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);

            // Act and Assert: the agent gets the refusal, and nothing was looked up or stored.
            assertThatThrownBy(() -> dutyService.startDuty(user, organizationId, dutyId, startRequest)).isSameAs(refusal);
            verifyNoInteractions(dutyValidator, dutyMapper, dutyRepository);
        }

        @ParameterizedTest
        @EnumSource(DutyStatus.class)
        @DisplayName("A start based on an outdated version stores nothing, also for an active duty")
        void outdatedVersion_storesNothing(DutyStatus status) {
            // Arrange: the duty was saved after the person read it.
            aLockedDuty(status);
            ConflictException refusal = new ConflictException(ExceptionDomainSkillsError.STA_DUTY_VERSION_OUTDATED);
            doThrow(refusal).when(dutyValidator).ensureVersion(storedDuty, 4);

            // Act and Assert: the refusal reaches the caller, and the duty was neither changed nor stored.
            assertThatThrownBy(() -> dutyService.startDuty(user, organizationId, dutyId, startRequest)).isSameAs(refusal);
            assertThat(storedDuty.getStatus()).isEqualTo(status);
            assertThat(storedDuty.getApproverUserId()).isEqualTo(previousApproverUserId);
            verifyNoInteractions(dutyMapper, dutyRepository);
        }

        @Test
        @DisplayName("A duty whose agent cannot do its runs is not started")
        void unusableAgent_storesNothing() {
            // Arrange: the agent of the duty cannot be used.
            aLockedDuty(DutyStatus.STOPPED);
            ValidationException refusal = new ValidationException(ExceptionDomainSkillsError.VAL_DUTY_AGENT_NOT_ACTIVE);
            doThrow(refusal).when(dutyValidator).ensureAgentUsable(organizationId, storedDuty.getAgentUserId());

            // Act and Assert: the start is refused without a change.
            assertStartRefusedWithoutAChange(refusal);
        }

        @Test
        @DisplayName("A duty whose named person cannot act on it is not started")
        void unusableNamedUser_storesNothing() {
            // Arrange: the named person of the duty cannot be used.
            aLockedDuty(DutyStatus.STOPPED);
            ValidationException refusal = new ValidationException(ExceptionDomainSkillsError.VAL_DUTY_NAMED_USER_NOT_ACTIVE_PERSON);
            doThrow(refusal).when(dutyValidator).ensureNamedUserUsable(organizationId, storedDuty.getNamedUserId());

            // Act and Assert: the start is refused without a change.
            assertStartRefusedWithoutAChange(refusal);
        }

        @Test
        @DisplayName("A duty whose repository takes no new work is not started")
        void unusableRepository_storesNothing() {
            // Arrange: the repository of the duty is archived.
            aLockedDuty(DutyStatus.STOPPED);
            ValidationException refusal = new ValidationException(ExceptionDomainSkillsError.VAL_REPOSITORY_ARCHIVED);
            doThrow(refusal).when(dutyValidator).ensureRepositoryUsable(organizationId, storedDuty.getRepositoryId());

            // Act and Assert: the start is refused without a change.
            assertStartRefusedWithoutAChange(refusal);
        }

        @ParameterizedTest(name = "a start at {0} of a duty due at {1} is first due on {2}")
        @CsvSource({
                "2026-11-30T05:00:00Z, 06:30, 2026-11-30",
                "2026-11-30T06:30:00Z, 06:30, 2026-11-30",
                "2026-11-30T06:30:01Z, 06:30, 2026-12-01",
                "2026-12-31T23:59:30Z, 06:30, 2027-01-01",
                "2026-12-31T00:00:00Z, 00:00, 2026-12-31"
        })
        @DisplayName("A started duty is due today in UTC until its start time has passed, and from tomorrow after it")
        void startTime_decidesBetweenTodayAndTomorrow(Instant moment, LocalTime startTime, LocalDate firstDueDay) {
            // Arrange: the stopped duty was never started, and the clock stands at the given moment.
            aLockedDutyThatCanBeSaved(DutyStatus.STOPPED);
            storedDuty.setStartTime(startTime);
            dutyService = aServiceAt(moment);

            // Act: the duty is started.
            dutyService.startDuty(user, organizationId, dutyId, startRequest);

            // Assert: the duty handed to the save holds the expected day.
            assertThat(storedDuty.getDueFrom()).isEqualTo(firstDueDay);
        }

        @ParameterizedTest(name = "{0} duty started at {1} is due from {2}")
        @CsvSource({
                "STOPPED, 2026-11-30T05:00:00Z, 2026-11-30",
                "STOPPED, 2026-11-30T07:00:00Z, 2026-12-01",
                "PAUSED, 2026-11-30T05:00:00Z, 2026-11-30",
                "PAUSED, 2026-11-30T07:00:00Z, 2026-12-01"
        })
        @DisplayName("A start after a week's stop or pause replaces the old day, so the missed days are not caught up")
        void earlierDueDay_isReplaced(DutyStatus status, Instant moment, LocalDate firstDueDay) {
            // Arrange: the duty has not been active for a week and still holds the day of its earlier start.
            aLockedDutyThatCanBeSaved(status);
            storedDuty.setDueFrom(LocalDate.parse("2026-11-23"));
            dutyService = aServiceAt(moment);

            // Act: the duty is started.
            dutyService.startDuty(user, organizationId, dutyId, startRequest);

            // Assert: the old day is gone.
            assertThat(storedDuty.getDueFrom()).isEqualTo(firstDueDay);
        }

        @Test
        @DisplayName("A repeated start of an active duty keeps the day from which it is due")
        void activeDuty_keepsItsDueDay() {
            // Arrange: the duty has been active for a week.
            aLockedDutyThatCanBeSaved(DutyStatus.ACTIVE);
            LocalDate earlierDueDay = LocalDate.parse("2026-11-23");
            storedDuty.setDueFrom(earlierDueDay);

            // Act: the duty is started again.
            dutyService.startDuty(user, organizationId, dutyId, startRequest);

            // Assert: the day is unchanged.
            assertThat(storedDuty.getDueFrom()).isEqualTo(earlierDueDay);
        }
    }

    @Nested
    @DisplayName("Stopping one duty of the organization")
    class StopDuty {

        // The organization has the duty in this status, and it can be locked and saved.
        private void aLockedDutyThatCanBeSaved(DutyStatus status) {
            storedDuty.setStatus(status);
            when(dutyValidator.ensureDutyExistsForUpdate(organizationId, dutyId)).thenReturn(storedDuty);
            when(dutyRepository.saveAndFlush(storedDuty)).thenReturn(savedDuty);
        }

        @ParameterizedTest
        @EnumSource(value = DutyStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "STOPPED")
        @DisplayName("An active or paused duty becomes stopped, keeps its approver and is shown as saved")
        void runningDuty_becomesStoppedAndKeepsItsApprover(DutyStatus status) {
            // Arrange: the saved duty has its own description.
            aLockedDutyThatCanBeSaved(status);
            DutyDetailResponse describedDuty = DutyDetailResponse.builder().id(dutyId).build();
            when(dutyMapper.toDetailResponse(savedDuty)).thenReturn(describedDuty);

            // Act: the duty is stopped.
            DutyDetailResponse dutyDetail = dutyService.stopDuty(user, organizationId, dutyId);

            // Assert: the saved duty is stopped, its approver is unchanged and the caller sees it.
            verify(dutyRepository).saveAndFlush(storedDuty);
            assertThat(storedDuty.getStatus()).isEqualTo(DutyStatus.STOPPED);
            assertThat(storedDuty.getApproverUserId()).isEqualTo(previousApproverUserId);
            assertThat(dutyDetail).isSameAs(describedDuty);
        }

        @Test
        @DisplayName("Nothing but the locking lookup can refuse a stop")
        void stoppedByAPerson_checksOnlyThatTheDutyExists() {
            // Arrange: the duty is active.
            aLockedDutyThatCanBeSaved(DutyStatus.ACTIVE);

            // Act: the duty is stopped.
            dutyService.stopDuty(user, organizationId, dutyId);

            // Assert: no version and no reference is checked.
            verify(dutyValidator).ensureDutyExistsForUpdate(organizationId, dutyId);
            verifyNoMoreInteractions(dutyValidator);
        }

        @ParameterizedTest
        @EnumSource(DutyStatus.class)
        @DisplayName("The stop is written first and then ends the open run, also for a duty that is already stopped")
        void anyDuty_cancelsItsOpenRunAfterTheSave(DutyStatus status) {
            // Arrange: the organization has the duty.
            aLockedDutyThatCanBeSaved(status);

            // Act: the duty is stopped.
            dutyService.stopDuty(user, organizationId, dutyId);

            // Assert: the run is cancelled after the save, because a person stopped the duty.
            InOrder steps = inOrder(dutyRepository, agentRunService);
            steps.verify(dutyRepository).saveAndFlush(storedDuty);
            steps.verify(agentRunService).cancelOpenRunsOfDuty(organizationId, dutyId,
                    AgentRunConstant.REASON_DUTY_STOPPED);
        }

        @Test
        @DisplayName("A stop keeps the day from which the duty was due")
        void stoppedDuty_keepsItsDueDay() {
            // Arrange: the duty is active and has been due for a week.
            aLockedDutyThatCanBeSaved(DutyStatus.ACTIVE);
            LocalDate earlierDueDay = LocalDate.parse("2026-11-23");
            storedDuty.setDueFrom(earlierDueDay);

            // Act: the duty is stopped.
            dutyService.stopDuty(user, organizationId, dutyId);

            // Assert: the day is unchanged.
            assertThat(storedDuty.getDueFrom()).isEqualTo(earlierDueDay);
        }

        // The row holds only the last status and a duty has no history, so after a stop
        // this info line is the only record of whether the duty was active or paused until then.
        @Test
        @DisplayName("One info line keeps the previous status and both versions, and nothing else")
        void stoppedDuty_logsThePreviousStatusAndBothVersions() {
            // Arrange: the duty is active at version 4, and the save raises it to 5.
            aLockedDutyThatCanBeSaved(DutyStatus.ACTIVE);

            // Act: the duty is stopped.
            dutyService.stopDuty(user, organizationId, dutyId);

            // Assert: the line holds exactly these four values, and there is no second one.
            verify(loggingService).info(any(), eq(LogLayer.SERVICE), eq(DutyServiceLogConstant.DUTY_STOP_SAVED),
                    eq(dutyId), eq(DutyStatus.ACTIVE), eq(4L), eq(5L));
            verify(loggingService, times(1)).info(any(), any(), any(), any(Object[].class));
        }

        @Test
        @DisplayName("An agent is refused before any duty is looked up")
        void agentCaller_isRefusedBeforeTheLookup() {
            // Arrange: the caller is an agent, which may not manage duties.
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);

            // Act and Assert: the agent gets the refusal, and nothing was looked up or stored.
            assertThatThrownBy(() -> dutyService.stopDuty(user, organizationId, dutyId)).isSameAs(refusal);
            verifyNoInteractions(dutyValidator, dutyMapper, dutyRepository, agentRunService);
        }

        @Test
        @DisplayName("A duty the organization does not have stores nothing")
        void unknownDuty_storesNothing() {
            // Arrange: the organization has no duty with the id.
            NotFoundException refusal = new NotFoundException(ExceptionDomainSkillsError.NOT_DUTY_FOUND);
            when(dutyValidator.ensureDutyExistsForUpdate(organizationId, dutyId)).thenThrow(refusal);

            // Act and Assert: the refusal reaches the caller, and nothing was stored or cancelled.
            assertThatThrownBy(() -> dutyService.stopDuty(user, organizationId, dutyId)).isSameAs(refusal);
            verifyNoInteractions(dutyMapper, dutyRepository, agentRunService);
        }
    }

    @Nested
    @DisplayName("Settling the daily start of a duty for a day")
    class SettleRunDay {

        private final LocalDate day = LocalDate.parse("2026-11-30");

        @ParameterizedTest
        @CsvSource({"1, true", "0, false"})
        @DisplayName("One changed row means that this call settled the day, and no changed row that it did not")
        void changedRows_tellWhetherTheDayWasSettled(int changedRows, boolean expectedAnswer) {
            // Arrange: the update of this duty of the organization changes that many rows.
            when(dutyRepository.settleRunDay(dutyId, organizationId, day)).thenReturn(changedRows);

            // Act: the day is settled.
            boolean settled = dutyService.settleRunDay(organizationId, dutyId, day);

            // Assert: the caller is told whether this call settled it.
            assertThat(settled).isEqualTo(expectedAnswer);
        }
    }

    @Nested
    @DisplayName("Settling the check of a duty for a day without a run")
    class SettleCheckedDay {

        private final LocalDate day = LocalDate.parse("2026-11-30");

        @ParameterizedTest
        @CsvSource({"1, true", "0, false"})
        @DisplayName("One changed row means that this call settled the checked day, and no changed row that it did not")
        void changedRows_tellWhetherTheCheckedDayWasSettled(int changedRows, boolean expectedAnswer) {
            // Arrange: the update of this duty of the organization changes that many rows.
            when(dutyRepository.settleCheckedDay(dutyId, organizationId, day)).thenReturn(changedRows);

            // Act: the checked day is settled.
            boolean settled = dutyService.settleCheckedDay(organizationId, dutyId, day);

            // Assert: the caller is told whether this call settled it.
            assertThat(settled).isEqualTo(expectedAnswer);
        }
    }

    @Nested
    @DisplayName("Clearing the checked days of all duties")
    class ClearCheckedDays {

        @ParameterizedTest
        @ValueSource(ints = {0, 3})
        @DisplayName("The answer is the number of duties whose checked day was cleared, also when that is none")
        void changedRows_areAnswered(int changedRows) {
            // Arrange: the update changes that many duties.
            when(dutyRepository.clearCheckedDays()).thenReturn(changedRows);

            // Act: the checked days are cleared.
            int clearedDutyCount = dutyService.clearCheckedDays();

            // Assert: the caller is told how many duties were changed.
            assertThat(clearedDutyCount).isEqualTo(changedRows);
        }
    }
}
