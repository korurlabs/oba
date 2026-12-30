package com.korur.oba.apps.skills.ingest.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.account.service.AccountService;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.UserGitEmailQueryService;
import com.korur.oba.apps.skills.ingest.constant.helper.IngestTextSanitizerLogConstant;
import com.korur.oba.apps.skills.ingest.constant.service.IngestServiceLogConstant;
import com.korur.oba.apps.skills.ingest.dto.request.IngestBatchRequest;
import com.korur.oba.apps.skills.ingest.dto.request.IngestHandoffRequest;
import com.korur.oba.apps.skills.ingest.dto.request.IngestMachineRequest;
import com.korur.oba.apps.skills.ingest.dto.request.IngestRepositoryRequest;
import com.korur.oba.apps.skills.ingest.dto.request.IngestSummaryRequest;
import com.korur.oba.apps.skills.ingest.dto.response.IngestBatchResponse;
import com.korur.oba.apps.skills.ingest.helper.IngestRateLimiter;
import com.korur.oba.apps.skills.ingest.helper.IngestTextSanitizer;
import com.korur.oba.apps.skills.ingest.mapper.IngestMapper;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.machine.entity.Machine;
import com.korur.oba.apps.skills.machine.service.MachineService;
import com.korur.oba.apps.skills.plan.service.PlanIngestService;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryService;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.service.SessionIngestService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IngestServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-10-20T09:00:00Z");
    private static final String SESSION_ID = "session-1";
    private static final String MACHINE_NAME = "laptop";
    private static final String REMOTE_URL = "git@github.com:example/app.git";
    private static final String REPOSITORY_NAME = "app";
    private static final String GIT_EMAIL = "ada@former-domain.example";

    @Mock
    private IngestRateLimiter ingestRateLimiter;
    @Mock
    private RepositoryService repositoryService;
    @Mock
    private MachineService machineService;
    @Mock
    private AccountService accountService;
    @Mock
    private UserGitEmailQueryService userGitEmailQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private SessionIngestService sessionIngestService;
    @Mock
    private PlanIngestService planIngestService;
    @Mock
    private IngestMapper ingestMapper;
    @Mock
    private LoggingService loggingService;

    private IngestServiceImpl service;
    private MachinePrincipal principal;
    private Repository repository;
    private Session session;

    @BeforeEach
    void setUp() {
        // The real sanitizer: a batch without U+0000 passes it unchanged, as the stubs below expect.
        IngestTextSanitizer ingestTextSanitizer = new IngestTextSanitizer(loggingService);
        service = new IngestServiceImpl(ingestRateLimiter, ingestTextSanitizer, repositoryService, machineService, accountService,
                userGitEmailQueryService, skillsUserQueryService, sessionIngestService, planIngestService, ingestMapper,
                Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
        principal = new MachinePrincipal(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                MACHINE_NAME);
        repository = Repository.builder().id(UUID.randomUUID()).build();
        session = Session.builder().id(UUID.randomUUID()).build();
    }

    private IngestBatchRequest batch(String gitAuthorEmail) {
        IngestSummaryRequest summary = new IngestSummaryRequest(null, null, null, NOW, null, null, null, null, null,
                null, null, null, null, null, gitAuthorEmail, null);
        Map<String, Object> event = Map.of("seq", 1, "at", NOW.toString(), "event", "SessionStart");
        return new IngestBatchRequest(SESSION_ID, new IngestRepositoryRequest(REMOTE_URL, REPOSITORY_NAME),
                new IngestMachineRequest(MACHINE_NAME, null, null), summary, List.of(event), null, null, null);
    }

    /** Stubs the user of the machine token as a person or an agent. */
    private void stubTokenUser(UserKind kind) {
        when(skillsUserQueryService.getEntityById(principal.userId()))
                .thenReturn(User.builder().id(principal.userId()).kind(kind).build());
    }

    /** Stubs the git email of the batch as one that the given user of the organization holds. */
    private void stubGitEmailHolder(UUID holderId) {
        when(userGitEmailQueryService.findUserIdByEmail(principal.organizationId(), GIT_EMAIL))
                .thenReturn(Optional.of(holderId));
    }

    /**
     * Stubs the writes of an accepted batch: the session is opened for the token's user and the
     * batch is applied with the given conflict user, so any other user or conflict fails the test.
     */
    private IngestBatchResponse stubAcceptedBatch(IngestBatchRequest request, UUID conflictUserId) {
        when(ingestRateLimiter.tryCharge(principal.tokenId())).thenReturn(Optional.empty());
        when(repositoryService.connectRepository(principal.organizationId(), REMOTE_URL, REPOSITORY_NAME))
                .thenReturn(repository);
        when(sessionIngestService.openSession(principal.organizationId(), repository.getId(), principal.userId(),
                principal.machineId(), SESSION_ID, NOW)).thenReturn(session);
        when(sessionIngestService.applyBatch(session, request, null, conflictUserId)).thenReturn(1L);
        IngestBatchResponse response = new IngestBatchResponse(SESSION_ID, 1L);
        when(ingestMapper.toBatchResponse(SESSION_ID, 1L)).thenReturn(response);
        return response;
    }

    @Nested
    class GitEmail {

        @Test
        void unknownGitEmail_isAcceptedForTheTokensUserWithoutAConflict() {
            IngestBatchRequest request = batch(GIT_EMAIL);
            when(userGitEmailQueryService.findUserIdByEmail(principal.organizationId(), GIT_EMAIL))
                    .thenReturn(Optional.empty());
            IngestBatchResponse expected = stubAcceptedBatch(request, null);

            IngestBatchResponse response = service.ingestBatch(principal, request);

            assertSame(expected, response);
            verify(loggingService).debug(any(), eq(LogLayer.SERVICE), eq(IngestServiceLogConstant.GIT_EMAIL_UNKNOWN),
                    eq(SESSION_ID), eq(principal.machineId()), eq(principal.organizationId()));
            verify(loggingService, never()).warn(any(), any(), any(String.class), any(Object[].class));
            verifyNoInteractions(skillsUserQueryService);
        }

        @Test
        void gitEmailOfAnotherMemberOnAPersonsBatch_isAcceptedForThePersonAndFlagsThatMember() {
            IngestBatchRequest request = batch(GIT_EMAIL);
            UUID otherMemberId = UUID.randomUUID();
            stubGitEmailHolder(otherMemberId);
            stubTokenUser(UserKind.HUMAN);
            IngestBatchResponse expected = stubAcceptedBatch(request, otherMemberId);

            IngestBatchResponse response = service.ingestBatch(principal, request);

            assertSame(expected, response);
            verify(loggingService).info(any(), eq(LogLayer.SERVICE), eq(IngestServiceLogConstant.IDENTITY_CONFLICT),
                    eq(SESSION_ID), eq(otherMemberId), eq(principal.userId()));
        }

        @Test
        void gitEmailOfTheTokensUser_isNoConflict() {
            IngestBatchRequest request = batch(GIT_EMAIL);
            stubGitEmailHolder(principal.userId());
            IngestBatchResponse expected = stubAcceptedBatch(request, null);

            IngestBatchResponse response = service.ingestBatch(principal, request);

            assertSame(expected, response);
            verifyNoInteractions(skillsUserQueryService);
        }

        @Test
        void batchWithoutGitEmail_looksUpNoHolderAndIsNoConflict() {
            IngestBatchRequest request = batch(null);
            IngestBatchResponse expected = stubAcceptedBatch(request, null);

            IngestBatchResponse response = service.ingestBatch(principal, request);

            assertSame(expected, response);
            verifyNoInteractions(userGitEmailQueryService, skillsUserQueryService);
        }

        @Test
        void gitEmailOfAMemberOnAnAgentsBatch_opensTheSessionForTheAgentNotForThatMember() {
            IngestBatchRequest request = batch(GIT_EMAIL);
            UUID personId = UUID.randomUUID();
            stubGitEmailHolder(personId);
            stubTokenUser(UserKind.AGENT);
            IngestBatchResponse expected = stubAcceptedBatch(request, null);

            IngestBatchResponse response = service.ingestBatch(principal, request);

            assertSame(expected, response);
            verify(sessionIngestService).openSession(principal.organizationId(), repository.getId(), principal.userId(),
                    principal.machineId(), SESSION_ID, NOW);
            verify(sessionIngestService, never()).openSession(any(), any(), eq(personId), any(), any(), any());
        }

        @Test
        void gitEmailOfAMemberOnAnAgentsBatch_isPassedOnToBeStoredAndFlagsNoConflict() {
            IngestBatchRequest request = batch(GIT_EMAIL);
            stubGitEmailHolder(UUID.randomUUID());
            stubTokenUser(UserKind.AGENT);
            IngestBatchResponse expected = stubAcceptedBatch(request, null);

            IngestBatchResponse response = service.ingestBatch(principal, request);

            assertSame(expected, response);
            ArgumentCaptor<IngestBatchRequest> applied = ArgumentCaptor.forClass(IngestBatchRequest.class);
            verify(sessionIngestService).applyBatch(eq(session), applied.capture(), isNull(), isNull());
            assertEquals(GIT_EMAIL, applied.getValue().summary().gitAuthorEmail());
            verify(loggingService, never()).info(any(), any(), eq(IngestServiceLogConstant.IDENTITY_CONFLICT),
                    any(Object[].class));
        }
    }

    @Nested
    @DisplayName("Receiving a batch of a session from a machine")
    class IngestBatch {

        @Test
        @DisplayName("A batch that ends the session closes its undecided plans after the batch's own plans are stored")
        void endedSession_closesItsUndecidedPlansAfterTheBatchsPlansAreStored() {
            // Arrange
            // The batch carries the session's SessionEnd, so the stored session is ended.
            session = Session.builder().id(UUID.randomUUID()).ended(true).build();
            // The machine's batch is accepted.
            IngestBatchRequest request = batch(null);
            stubAcceptedBatch(request, null);

            // Act: the machine sends the batch.
            service.ingestBatch(principal, request);

            // Assert: a plan the last batch revised is stored first, then closed with the session's other open plans.
            InOrder order = inOrder(planIngestService);
            order.verify(planIngestService).storePlans(session, null);
            order.verify(planIngestService).closeUndecidedPlans(session);
        }

        @Test
        @DisplayName("A batch of a running session closes none of its plans")
        void runningSession_closesNoPlan() {
            // Arrange
            // The session has not ended, and the machine's batch is accepted.
            IngestBatchRequest request = batch(null);
            stubAcceptedBatch(request, null);

            // Act: the machine sends the batch.
            service.ingestBatch(principal, request);

            // Assert: the session's plans keep waiting for their verdict.
            verify(planIngestService, never()).closeUndecidedPlans(any());
        }
    }

    @Nested
    class MachineLock {

        @Test
        void activeMachine_isLockedAfterTheSessionIsWrittenAndRecordedAsTheLockedInstance() {
            IngestBatchRequest request = batch(null);
            IngestBatchResponse expected = stubAcceptedBatch(request, null);
            Machine locked = Machine.builder().machineName(MACHINE_NAME).build();
            when(machineService.lockActiveMachine(principal)).thenReturn(locked);

            IngestBatchResponse response = service.ingestBatch(principal, request);

            assertSame(expected, response);
            InOrder order = inOrder(sessionIngestService, planIngestService, machineService);
            order.verify(sessionIngestService).applyBatch(session, request, null, null);
            order.verify(planIngestService).storePlans(session, null);
            order.verify(machineService).lockActiveMachine(principal);
            order.verify(machineService).recordSeen(locked, null, null);
        }

        @Test
        void machineRetiredAfterItsTokenWasChecked_refusesTheBatchAndRecordsNothingOnTheMachine() {
            IngestBatchRequest request = batch(null);
            when(ingestRateLimiter.tryCharge(principal.tokenId())).thenReturn(Optional.empty());
            when(repositoryService.connectRepository(principal.organizationId(), REMOTE_URL, REPOSITORY_NAME))
                    .thenReturn(repository);
            when(sessionIngestService.openSession(principal.organizationId(), repository.getId(), principal.userId(),
                    principal.machineId(), SESSION_ID, NOW)).thenReturn(session);
            when(machineService.lockActiveMachine(principal))
                    .thenThrow(new UnauthorizedException(ExceptionDomainSkillsError.SEC_MACHINE_TOKEN_INVALID));

            UnauthorizedException exception = assertThrows(UnauthorizedException.class,
                    () -> service.ingestBatch(principal, request));

            assertEquals("SKL_SEC_003", exception.getErrorCode());
            verify(machineService, never()).recordSeen(any(), any(), any());
            verify(machineService, never()).recordUsage(any(), any(), any(), any());
            verifyNoInteractions(ingestMapper);
        }
    }

    @Nested
    class RateLimit {

        @Test
        void batchOverTheTokensBudget_isRefusedBeforeItsTextIsSanitizedOrStored() {
            IngestBatchRequest received = batch(null);
            IngestBatchRequest request = new IngestBatchRequest(SESSION_ID, received.repository(), received.machine(),
                    received.summary(), received.events(),
                    List.of(new IngestHandoffRequest("export/screen.png", "\uFFFDPNG\u0000\u0000", NOW)), null, null);
            Duration waitForTheNextWindow = Duration.ofSeconds(42);
            when(ingestRateLimiter.tryCharge(principal.tokenId())).thenReturn(Optional.of(waitForTheNextWindow));

            TooManyRequestsException refusal = assertThrows(TooManyRequestsException.class,
                    () -> service.ingestBatch(principal, request));

            // The recorder learns only how long to wait, never the budget.
            assertEquals(waitForTheNextWindow, refusal.getRetryAfter());
            assertNull(refusal.getErrorValues());

            verify(loggingService, never()).warn(any(), any(), eq(IngestTextSanitizerLogConstant.HANDOFF_SKIPPED),
                    any(Object[].class));
            verifyNoInteractions(repositoryService, machineService, sessionIngestService, planIngestService);
        }
    }
}
