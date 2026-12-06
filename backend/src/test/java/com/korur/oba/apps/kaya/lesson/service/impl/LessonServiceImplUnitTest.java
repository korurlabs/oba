package com.korur.oba.apps.kaya.lesson.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.lesson.constant.LessonConstant;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonDecisionRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonDeliveryRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonEvidenceRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonRequest;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDeliveryCreatedResponse;
import com.korur.oba.apps.kaya.lesson.entity.Lesson;
import com.korur.oba.apps.kaya.lesson.entity.LessonEvidence;
import com.korur.oba.apps.kaya.lesson.enums.LessonDecision;
import com.korur.oba.apps.kaya.lesson.enums.LessonEvidenceKind;
import com.korur.oba.apps.kaya.lesson.enums.LessonEvidenceSource;
import com.korur.oba.apps.kaya.lesson.enums.LessonStatus;
import com.korur.oba.apps.kaya.lesson.helper.LessonDeliveryRateLimiter;
import com.korur.oba.apps.kaya.lesson.mapper.LessonMapperImpl;
import com.korur.oba.apps.kaya.lesson.repository.LessonEvidenceRepository;
import com.korur.oba.apps.kaya.lesson.repository.LessonRepository;
import com.korur.oba.apps.kaya.lesson.service.LessonQueryService;
import com.korur.oba.apps.kaya.lesson.validator.LessonValidator;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LessonServiceImplUnitTest {

    private static final String REMOTE = "git@github.com:example/app.git";
    private static final String WEB_URL = "https://app.example.com";
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final String PULL_REQUEST_URL = "https://github.com/example/app/pull/42#discussion_r1";

    @Mock
    private LessonRepository lessonRepository;
    @Mock
    private LessonEvidenceRepository lessonEvidenceRepository;
    @Mock
    private LessonQueryService lessonQueryService;
    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private LessonDeliveryRateLimiter lessonDeliveryRateLimiter;
    @Mock
    private LoggingService loggingService;

    private final MachinePrincipal principal =
            new MachinePrincipal(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "laptop");
    private final LessonDeliveryRequest repoWideLesson =
            new LessonDeliveryRequest(REMOTE, "Run the migration first", "The entity landed before its table.", true, null,
                    null, null, null);
    private LessonServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new LessonServiceImpl(lessonRepository, lessonEvidenceRepository, lessonQueryService, repositoryQueryService,
                organizationAccessQueryService, userAccessHelper, new AgentValidator(mock(UserQueryService.class), loggingService),
                new LessonValidator(userAccessHelper, repositoryQueryService, loggingService), new LessonMapperImpl(),
                new DeliveryProposalProperties(WEB_URL), lessonDeliveryRateLimiter, loggingService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /**
     * A lesson added from a checkout is charged before its transaction, to its token and then to its
     * user, whose budget the lessons added in the web app share.
     */
    @Nested
    class ProposalRateLimit {

        @Test
        void admitCreateFromCheckout_tokenOverTheBudget_throwsTooManyRequestsAndChargesNoUser() {
            // Arrange
            when(lessonDeliveryRateLimiter.tryChargeProposal(principal.tokenId())).thenReturn(Optional.of(Duration.ofSeconds(42)));

            // Act
            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitCreate(principal));

            // Assert
            assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatusCode());
            assertEquals("KAY_SEC_004", exception.getErrorCode());
            assertEquals(LessonConstant.DELIVERY_PROPOSALS_PER_MINUTE, exception.getErrorValues().get(LessonConstant.FIELD_LIMIT));
            assertEquals(LessonConstant.POLICY_TOKEN_LESSONS_PER_MINUTE,
                    exception.getErrorValues().get(LessonConstant.FIELD_POLICY));
            assertEquals(Duration.ofSeconds(42), exception.getRetryAfter());
            // A lesson the token may not add costs its user's other machines nothing.
            verify(lessonDeliveryRateLimiter, never()).tryChargeUserLesson(any());
            verifyNoInteractions(lessonQueryService, repositoryQueryService, lessonRepository);
        }

        @Test
        void admitCreateFromCheckout_userOverTheBudget_throwsTooManyRequestsWithTheUsersLimit() {
            // Arrange: the user's other tokens or the web app used up the budget this token still has.
            when(lessonDeliveryRateLimiter.tryChargeProposal(principal.tokenId())).thenReturn(Optional.empty());
            when(lessonDeliveryRateLimiter.tryChargeUserLesson(principal.userId())).thenReturn(Optional.of(Duration.ofSeconds(25)));

            // Act
            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitCreate(principal));

            // Assert
            assertEquals("KAY_SEC_004", exception.getErrorCode());
            assertEquals(LessonConstant.USER_LESSONS_PER_MINUTE, exception.getErrorValues().get(LessonConstant.FIELD_LIMIT));
            assertEquals(LessonConstant.POLICY_USER_LESSONS_PER_MINUTE,
                    exception.getErrorValues().get(LessonConstant.FIELD_POLICY));
            assertEquals(Duration.ofSeconds(25), exception.getRetryAfter());
            verifyNoInteractions(lessonQueryService, repositoryQueryService, lessonRepository);
        }

        @Test
        void admitCreateFromCheckout_withinTheBudgets_chargesTheTokenAndThenItsUser() {
            when(lessonDeliveryRateLimiter.tryChargeProposal(principal.tokenId())).thenReturn(Optional.empty());
            when(lessonDeliveryRateLimiter.tryChargeUserLesson(principal.userId())).thenReturn(Optional.empty());

            service.admitCreate(principal);

            InOrder charges = inOrder(lessonDeliveryRateLimiter);
            charges.verify(lessonDeliveryRateLimiter).tryChargeProposal(principal.tokenId());
            charges.verify(lessonDeliveryRateLimiter).tryChargeUserLesson(principal.userId());
            verifyNoMoreInteractions(lessonDeliveryRateLimiter);
            verifyNoInteractions(lessonQueryService, repositoryQueryService, lessonRepository);
        }

        @Test
        void admitCreateFromCheckout_runsOutsideAnyTransaction() throws NoSuchMethodException {
            // A refused lesson must not take a connection of the pool, which a transaction takes when it begins.
            Transactional transactional = LessonServiceImpl.class.getMethod("admitCreate", MachinePrincipal.class)
                    .getAnnotation(Transactional.class);

            assertEquals(Propagation.NOT_SUPPORTED, transactional.propagation());
        }

        @Test
        void createFromCheckout_addsTheLessonWithoutACharge_becauseItsAdmissionCharged() {
            // Arrange
            User user = User.builder().build();
            user.setId(principal.userId());
            UUID lessonId = UUID.randomUUID();
            when(lessonQueryService.getActingUser(principal)).thenReturn(user);
            when(lessonRepository.save(any(Lesson.class))).thenAnswer(invocation -> {
                Lesson lesson = invocation.getArgument(0);
                lesson.setId(lessonId);
                return lesson;
            });

            // Act
            LessonDeliveryCreatedResponse created = service.create(principal, repoWideLesson);

            // Assert
            assertEquals(lessonId, created.id());
            verify(lessonRepository).save(any(Lesson.class));
            verifyNoInteractions(lessonDeliveryRateLimiter);
        }
    }

    @Nested
    class WebCreateRateLimit {

        private final User user = User.builder().id(UUID.randomUUID()).build();

        @Test
        void admitCreate_memberOverTheBudget_throwsTooManyRequestsWithTheWaitAndTouchesNothing() {
            // Arrange
            when(lessonDeliveryRateLimiter.tryChargeUserLesson(user.getId())).thenReturn(Optional.of(Duration.ofSeconds(25)));

            // Act
            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class, () -> service.admitCreate(user));

            // Assert
            assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatusCode());
            assertEquals("KAY_SEC_004", exception.getErrorCode());
            assertEquals(LessonConstant.USER_LESSONS_PER_MINUTE, exception.getErrorValues().get(LessonConstant.FIELD_LIMIT));
            assertEquals(LessonConstant.POLICY_USER_LESSONS_PER_MINUTE,
                    exception.getErrorValues().get(LessonConstant.FIELD_POLICY));
            assertEquals(Duration.ofSeconds(25), exception.getRetryAfter());
            verifyNoInteractions(lessonQueryService, repositoryQueryService, lessonRepository);
        }

        @Test
        void admitCreate_withinTheBudget_chargesTheMemberOnly() {
            when(lessonDeliveryRateLimiter.tryChargeUserLesson(user.getId())).thenReturn(Optional.empty());

            service.admitCreate(user);

            verify(lessonDeliveryRateLimiter).tryChargeUserLesson(user.getId());
            verifyNoMoreInteractions(lessonDeliveryRateLimiter);
            verifyNoInteractions(lessonQueryService, repositoryQueryService, lessonRepository);
        }

        @Test
        void admitCreate_runsOutsideAnyTransaction() throws NoSuchMethodException {
            // A refused lesson must not take a connection of the pool, which a transaction takes when it begins.
            Transactional transactional = LessonServiceImpl.class.getMethod("admitCreate", User.class)
                    .getAnnotation(Transactional.class);

            assertEquals(Propagation.NOT_SUPPORTED, transactional.propagation());
        }
    }

    /**
     * Who lets a lesson reach sessions without a second person: an ADMIN or OWNER, who decides on the
     * lessons of others anyway. A MEMBER's lesson, and a MEMBER's edit, wait for a decision.
     */
    @Nested
    class UserChainStatus {

        private final User author = person();
        private final LessonRequest request = new LessonRequest("Run the migration first", "The entity landed first.", null);

        @Test
        void create_byOwner_isApproved() {
            givenRole(author, OrganizationMemberRole.OWNER);
            when(lessonRepository.save(any(Lesson.class))).thenAnswer(returnsFirstArg());

            service.create(author, principal.organizationId(), request);

            assertEquals(LessonStatus.APPROVED, savedLesson().getStatus());
        }

        @Test
        void create_byMember_isProposed() {
            givenRole(author, OrganizationMemberRole.MEMBER);
            when(lessonRepository.save(any(Lesson.class))).thenAnswer(returnsFirstArg());

            service.create(author, principal.organizationId(), request);

            assertEquals(LessonStatus.PROPOSED, savedLesson().getStatus());
        }

        @Test
        void update_byMemberOfAnApprovedLesson_putsItBackToProposed() {
            Lesson lesson = lesson(author.getId(), LessonStatus.APPROVED);
            when(lessonQueryService.getEntity(principal.organizationId(), lesson.getId())).thenReturn(lesson);
            givenRole(author, OrganizationMemberRole.MEMBER);
            when(lessonRepository.saveAndFlush(lesson)).thenReturn(lesson);

            service.update(author, principal.organizationId(), lesson.getId(), request);

            assertEquals(LessonStatus.PROPOSED, lesson.getStatus());
            assertEquals(request.title(), lesson.getTitle());
        }

        @Test
        void update_byAdminOfAnApprovedLesson_keepsItApproved() {
            User admin = person();
            Lesson lesson = lesson(author.getId(), LessonStatus.APPROVED);
            when(lessonQueryService.getEntity(principal.organizationId(), lesson.getId())).thenReturn(lesson);
            givenRole(admin, OrganizationMemberRole.ADMIN);
            when(lessonRepository.saveAndFlush(lesson)).thenReturn(lesson);

            service.update(admin, principal.organizationId(), lesson.getId(), request);

            assertEquals(LessonStatus.APPROVED, lesson.getStatus());
        }
    }

    /**
     * A decision lets a lesson reach every later session or stops it, so it is made by an ADMIN or
     * OWNER who neither wrote the lesson nor owns the agent that did, and only where it applies.
     */
    @Nested
    class Decide {

        private final User reviewer = person();
        private final UUID authorId = UUID.randomUUID();

        @Test
        void decide_author_throwsForbiddenWithOwnDecisionCodeAndSavesNothing() {
            Lesson lesson = givenLesson(reviewer.getId(), LessonStatus.PROPOSED);

            ForbiddenException exception = assertThrows(ForbiddenException.class, () -> service.decide(
                    reviewer, principal.organizationId(), lesson.getId(), decision(LessonDecision.APPROVE, null)));

            assertEquals("KAY_LSN_002", exception.getErrorCode());
            assertEquals(LessonStatus.PROPOSED, lesson.getStatus());
            verify(lessonRepository, never()).saveAndFlush(any(Lesson.class));
        }

        @Test
        void decide_ownerOfTheAgentThatWroteIt_throwsForbiddenWithOwnDecisionCodeAndSavesNothing() {
            Lesson lesson = givenLesson(authorId, LessonStatus.PROPOSED);
            when(userAccessHelper.findOwnedAgentIds(reviewer, principal.organizationId())).thenReturn(Set.of(authorId));

            ForbiddenException exception = assertThrows(ForbiddenException.class, () -> service.decide(
                    reviewer, principal.organizationId(), lesson.getId(), decision(LessonDecision.APPROVE, null)));

            assertEquals("KAY_LSN_002", exception.getErrorCode());
            verify(lessonRepository, never()).saveAndFlush(any(Lesson.class));
        }

        @Test
        void decide_belowAdmin_isRefusedBeforeTheLessonIsRead() {
            ForbiddenException refusal = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
            doThrow(refusal).when(userAccessHelper).requireAdmin(reviewer, principal.organizationId());

            ForbiddenException thrown = assertThrows(ForbiddenException.class, () -> service.decide(
                    reviewer, principal.organizationId(), UUID.randomUUID(), decision(LessonDecision.APPROVE, null)));

            assertEquals(refusal, thrown);
            verifyNoInteractions(lessonQueryService, lessonRepository);
        }

        @Test
        void approve_proposedLesson_isApprovedWithTheDecisionRecorded() {
            Lesson lesson = givenLesson(authorId, LessonStatus.PROPOSED);
            when(lessonRepository.saveAndFlush(lesson)).thenReturn(lesson);

            service.decide(reviewer, principal.organizationId(), lesson.getId(), decision(LessonDecision.APPROVE, null));

            assertEquals(LessonStatus.APPROVED, lesson.getStatus());
            assertEquals(reviewer.getId(), lesson.getDecidedByUserId());
            assertEquals(NOW, lesson.getDecidedAt());
            assertNull(lesson.getDecisionReason());
            verify(lessonQueryService).toDetailResponse(reviewer, principal.organizationId(), lesson);
        }

        @Test
        void approve_approvedLesson_keepsItApprovedAndRestartsTheRecurrenceCount() {
            Lesson lesson = givenLesson(authorId, LessonStatus.APPROVED);
            lesson.setDecidedByUserId(UUID.randomUUID());
            lesson.setDecidedAt(NOW.minus(Duration.ofDays(30)));
            when(lessonRepository.saveAndFlush(lesson)).thenReturn(lesson);

            service.decide(reviewer, principal.organizationId(), lesson.getId(),
                    decision(LessonDecision.APPROVE, "Still holds"));

            assertEquals(LessonStatus.APPROVED, lesson.getStatus());
            assertEquals(NOW, lesson.getDecidedAt());
            assertEquals("Still holds", lesson.getDecisionReason());
        }

        @Test
        void reject_proposedLesson_isRejectedWithItsReason() {
            Lesson lesson = givenLesson(authorId, LessonStatus.PROPOSED);
            when(lessonRepository.saveAndFlush(lesson)).thenReturn(lesson);

            service.decide(reviewer, principal.organizationId(), lesson.getId(),
                    decision(LessonDecision.REJECT, "Already in the contributing guide"));

            assertEquals(LessonStatus.REJECTED, lesson.getStatus());
            assertEquals("Already in the contributing guide", lesson.getDecisionReason());
        }

        @Test
        void retire_approvedLesson_isRetired() {
            Lesson lesson = givenLesson(authorId, LessonStatus.APPROVED);
            when(lessonRepository.saveAndFlush(lesson)).thenReturn(lesson);

            service.decide(reviewer, principal.organizationId(), lesson.getId(),
                    decision(LessonDecision.RETIRE, "The migration tool does this now"));

            assertEquals(LessonStatus.RETIRED, lesson.getStatus());
        }

        @Test
        void decisionsThatDoNotApply_throwConflictWithNotDecidableCodeAndSaveNothing() {
            List<Object[]> refused = List.of(
                    new Object[] {LessonStatus.APPROVED, LessonDecision.REJECT},
                    new Object[] {LessonStatus.PROPOSED, LessonDecision.RETIRE},
                    new Object[] {LessonStatus.REJECTED, LessonDecision.APPROVE},
                    new Object[] {LessonStatus.REJECTED, LessonDecision.RETIRE},
                    new Object[] {LessonStatus.RETIRED, LessonDecision.APPROVE},
                    new Object[] {LessonStatus.RETIRED, LessonDecision.REJECT});
            for (Object[] pair : refused) {
                LessonStatus status = (LessonStatus) pair[0];
                LessonDecision decision = (LessonDecision) pair[1];
                Lesson lesson = givenLesson(authorId, status);

                ConflictException exception = assertThrows(ConflictException.class, () -> service.decide(
                        reviewer, principal.organizationId(), lesson.getId(), decision(decision, "A reason")));

                assertEquals("KAY_LSN_001", exception.getErrorCode(), status + " " + decision);
                assertEquals(status, lesson.getStatus());
            }
            verify(lessonRepository, never()).saveAndFlush(any(Lesson.class));
        }

        private Lesson givenLesson(UUID userId, LessonStatus status) {
            Lesson lesson = lesson(userId, status);
            when(lessonQueryService.getEntity(principal.organizationId(), lesson.getId())).thenReturn(lesson);
            return lesson;
        }

        private LessonDecisionRequest decision(LessonDecision decision, String reason) {
            return new LessonDecisionRequest(decision, reason);
        }
    }

    /**
     * Evidence links only to places a reviewer already trusts, so a link elsewhere is refused with
     * its own code before anything is written.
     */
    @Nested
    class Evidence {

        private final User user = person();

        @BeforeEach
        void setUp() {
            when(lessonQueryService.getActingUser(principal)).thenReturn(user);
        }

        @Test
        void createFromCheckout_withEvidence_savesTheLessonAsProposedAndItsProposalEvidence() {
            UUID lessonId = UUID.randomUUID();
            when(lessonRepository.save(any(Lesson.class))).thenAnswer(invocation -> {
                Lesson lesson = invocation.getArgument(0);
                lesson.setId(lessonId);
                return lesson;
            });
            when(lessonEvidenceRepository.save(any(LessonEvidence.class))).thenAnswer(returnsFirstArg());

            service.create(principal, withEvidence(PULL_REQUEST_URL));

            assertEquals(LessonStatus.PROPOSED, savedLesson().getStatus());
            ArgumentCaptor<LessonEvidence> evidence = ArgumentCaptor.forClass(LessonEvidence.class);
            verify(lessonEvidenceRepository).save(evidence.capture());
            assertEquals(LessonEvidenceKind.PROPOSAL, evidence.getValue().getKind());
            assertEquals(lessonId, evidence.getValue().getLessonId());
            assertEquals(user.getId(), evidence.getValue().getUserId());
            assertEquals(PULL_REQUEST_URL, evidence.getValue().getUrl());
        }

        @Test
        void createFromCheckout_badEvidenceUrl_throwsValidationWithEvidenceUrlCodeAndSavesNothing() {
            when(repositoryQueryService.getRepositories(principal.organizationId())).thenReturn(List.of());
            List<String> refused = List.of(
                    "http://github.com/example/app/pull/42",
                    "https://example.org/example/app/pull/42",
                    "https://github.com.example.org/example/app/pull/42",
                    "https://github.com/" + "a".repeat(LessonConstant.EVIDENCE_URL_MAX_LENGTH),
                    "not a url");
            for (String url : refused) {
                ValidationException exception = assertThrows(ValidationException.class,
                        () -> service.create(principal, withEvidence(url)));

                assertEquals("KAY_VAL_018", exception.getErrorCode(), url);
            }
            verifyNoInteractions(lessonRepository, lessonEvidenceRepository);
        }

        @Test
        void addEvidence_ticketHostOfARepositoryOfTheOrganization_savesARecurrence() {
            Lesson lesson = lesson(UUID.randomUUID(), LessonStatus.APPROVED);
            when(lessonQueryService.getDeliveredEntity(principal, lesson.getId())).thenReturn(lesson);
            when(repositoryQueryService.getRepositories(principal.organizationId())).thenReturn(List.of(
                    new RepositoryResponse(UUID.randomUUID(), "app", "github.com/example/app",
                            "https://tickets.example.com/browse/{key}", RepositoryStatus.ACTIVE, NOW, NOW)));
            when(lessonEvidenceRepository.save(any(LessonEvidence.class))).thenAnswer(returnsFirstArg());

            service.addEvidence(principal, lesson.getId(), new LessonEvidenceRequest(LessonEvidenceSource.HUMAN_CORRECTION,
                    "https://tickets.example.com/browse/APP-7", "Run the migration first.", null));

            ArgumentCaptor<LessonEvidence> evidence = ArgumentCaptor.forClass(LessonEvidence.class);
            verify(lessonEvidenceRepository).save(evidence.capture());
            assertEquals(LessonEvidenceKind.RECURRENCE, evidence.getValue().getKind());
            assertEquals(lesson.getId(), evidence.getValue().getLessonId());
        }

        @Test
        void addEvidence_badUrl_throwsValidationWithEvidenceUrlCodeAndSavesNothing() {
            Lesson lesson = lesson(UUID.randomUUID(), LessonStatus.APPROVED);
            when(lessonQueryService.getDeliveredEntity(principal, lesson.getId())).thenReturn(lesson);
            when(repositoryQueryService.getRepositories(principal.organizationId())).thenReturn(List.of());

            ValidationException exception = assertThrows(ValidationException.class, () -> service.addEvidence(principal,
                    lesson.getId(), new LessonEvidenceRequest(LessonEvidenceSource.CI_FAILURE,
                            "https://ci.example.org/run/1", "The build failed.", null)));

            assertEquals("KAY_VAL_018", exception.getErrorCode());
            verifyNoInteractions(lessonEvidenceRepository);
        }

        private LessonDeliveryRequest withEvidence(String url) {
            return new LessonDeliveryRequest(REMOTE, "Run the migration first", "The entity landed first.", true, null,
                    LessonEvidenceSource.PR_REVIEW, url, "Run the migration before you change the entity.");
        }
    }

    private void givenRole(User user, OrganizationMemberRole role) {
        when(organizationAccessQueryService.verifyTenantAccess(user, principal.organizationId()))
                .thenReturn(OrganizationMember.builder().role(role).build());
    }

    private Lesson savedLesson() {
        ArgumentCaptor<Lesson> saved = ArgumentCaptor.forClass(Lesson.class);
        verify(lessonRepository).save(saved.capture());
        return saved.getValue();
    }

    private Lesson lesson(UUID userId, LessonStatus status) {
        Lesson lesson = Lesson.builder().organizationId(principal.organizationId()).userId(userId).title("Old title")
                .body("Old text").status(status).build();
        lesson.setId(UUID.randomUUID());
        return lesson;
    }

    private static User person() {
        return User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
    }
}
