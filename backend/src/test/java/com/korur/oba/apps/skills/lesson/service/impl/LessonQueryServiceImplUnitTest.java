package com.korur.oba.apps.skills.lesson.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

// 4. Internal
import com.korur.oba.apps.skills.lesson.mapper.LessonMapper;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.lesson.constant.LessonConstant;
import com.korur.oba.apps.skills.lesson.dto.derived.LessonDelivery;
import com.korur.oba.apps.skills.lesson.dto.projection.LessonDeliveryProjection;
import com.korur.oba.apps.skills.lesson.dto.projection.LessonDeliveryStateProjection;
import com.korur.oba.apps.skills.lesson.dto.request.LessonDeliveryQueryRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonQueryRequest;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDeliveryResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDetailResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonListResponse;
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonEvidenceResponse;
import com.korur.oba.apps.skills.lesson.entity.Lesson;
import com.korur.oba.apps.skills.lesson.entity.LessonEvidence;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceKind;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceSource;
import com.korur.oba.apps.skills.lesson.enums.LessonStatus;
import com.korur.oba.apps.skills.lesson.helper.LessonDeliveryRateLimiter;
import com.korur.oba.apps.skills.lesson.helper.LessonEtagHelper;
import com.korur.oba.apps.skills.lesson.repository.LessonEvidenceRepository;
import com.korur.oba.apps.skills.lesson.repository.LessonRepository;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.dojo.dto.SortResolver;

import static com.korur.oba.apps.skills.lesson.mock_data.LessonDeliveryMocks.row;
import static com.korur.oba.apps.skills.lesson.mock_data.LessonDeliveryMocks.rows;
import static com.korur.oba.apps.skills.lesson.mock_data.LessonDeliveryMocks.stateOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LessonQueryServiceImplUnitTest {

    private static final String REMOTE = "git@github.com:example/app.git";
    private static final int LESSONS = 123;
    // The time a refusing budget names until its window ends.
    private static final Duration WAIT = Duration.ofSeconds(17);

    @Mock
    private LessonRepository lessonRepository;
    @Mock
    private LessonEvidenceRepository lessonEvidenceRepository;
    @Mock
    private SessionQueryService sessionQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;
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
    private LessonQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new LessonQueryServiceImpl(lessonRepository, lessonEvidenceRepository, sessionQueryService,
                skillsUserQueryService, repositoryQueryService, userAccessHelper,
                lessonDeliveryRateLimiter, new LessonMapper(repositoryQueryService, skillsUserQueryService,
                        new DeliveryProposalProperties("https://app.example.com")), loggingService,
                new SortResolver(new LoggingService()));
        // Every read is within the budgets unless a test says otherwise; a read refused before the
        // charge never asks.
        lenient().when(lessonDeliveryRateLimiter.tryChargeRead(principal.tokenId())).thenReturn(Optional.empty());
        lenient().when(lessonDeliveryRateLimiter.tryChargeUserRead(principal.userId())).thenReturn(Optional.empty());
        lenient().when(lessonDeliveryRateLimiter.tryChargeOrganizationRead(principal.organizationId())).thenReturn(Optional.empty());
    }

    private static LessonDeliveryQueryRequest searched(Integer page, String search) {
        LessonDeliveryQueryRequest request = request(page, null, null);
        request.setSearch(search);
        return request;
    }

    private static LessonDeliveryQueryRequest request(Integer page, Integer amount, String etag) {
        LessonDeliveryQueryRequest request = new LessonDeliveryQueryRequest();
        request.setRemoteUrl(REMOTE);
        if (page != null) {
            request.setPage(page);
        }
        if (amount != null) {
            request.setAmount(amount);
        }
        request.setEtag(etag);
        return request;
    }

    /**
     * Answers the state and the pages from lessons as they are at each call, so a test can change
     * them between two pages.
     */
    private void givenLessons(List<LessonDeliveryProjection> lessons) {
        when(repositoryQueryService.getRepositories(principal.organizationId())).thenReturn(List.of());
        when(lessonRepository.findDeliveryState(principal.organizationId(), null, "APPROVED"))
                .thenAnswer(invocation -> stateOf(lessons));
        lenient().when(lessonRepository.findDeliveryLessons(eq(principal.organizationId()), eq(null), eq(LessonStatus.APPROVED), any()))
                .thenAnswer(invocation -> {
                    Pageable page = invocation.getArgument(3);
                    return lessons.stream().skip(page.getOffset()).limit(page.getPageSize()).toList();
                });
    }

    private static List<String> titles(Page<LessonDeliveryResponse> page) {
        return page.getContent().stream().map(LessonDeliveryResponse::title).toList();
    }

    @Nested
    class ListForCheckout {

        @Test
        void withoutPaging_returnsTheNewest100AsPage1Of2() {
            givenLessons(rows(LESSONS));

            LessonDelivery delivery = service.listForCheckout(principal, request(null, null, null));

            Page<LessonDeliveryResponse> page = delivery.lessons();
            assertEquals(100, page.getNumberOfElements());
            assertEquals("lesson 1", titles(page).get(0));
            assertEquals("lesson 100", titles(page).get(99));
            assertEquals(LESSONS, page.getTotalElements());
            assertEquals(2, page.getTotalPages());
            assertFalse(page.isLast());
            assertEquals("v2u-" + stateOf(rows(LESSONS)).getDigest(), delivery.etag());
        }

        @Test
        void withoutPaging_namesItsAnswerByTheUnpagedFormThatPage1NeverMatches() {
            givenLessons(rows(LESSONS));

            String unpaged = service.listForCheckout(principal, request(null, null, null)).etag();
            String paged = service.listForCheckout(principal, request(1, null, null)).etag();

            assertEquals(LessonEtagHelper.unpagedEtagOf(stateOf(rows(LESSONS))), unpaged);
            assertEquals(LessonEtagHelper.pagedEtagOf(stateOf(rows(LESSONS))), paged);
            assertNotEquals(unpaged, paged);
            assertFalse(LessonEtagHelper.matches("\"" + unpaged + "\"", paged));
            assertFalse(LessonEtagHelper.matches("\"" + paged + "\"", unpaged));
        }

        @Test
        void withoutPaging_unpagedFormChangesWithTheLessons() {
            List<LessonDeliveryProjection> lessons = rows(LESSONS);
            givenLessons(lessons);
            String before = service.listForCheckout(principal, request(null, null, null)).etag();

            lessons.remove(LESSONS - 1);

            assertNotEquals(before, service.listForCheckout(principal, request(null, null, null)).etag());
        }

        @Test
        void laterPageWithTheEtagOfPage1_returnsTheRestWithTheSameEtag() {
            givenLessons(rows(LESSONS));
            String etag = service.listForCheckout(principal, request(1, null, null)).etag();

            LessonDelivery second = service.listForCheckout(principal, request(2, null, "\"" + etag + "\""));

            assertEquals(23, second.lessons().getNumberOfElements());
            assertEquals("lesson 101", titles(second.lessons()).get(0));
            assertEquals("lesson 123", titles(second.lessons()).get(22));
            assertTrue(second.lessons().isLast());
            assertEquals(etag, second.etag());
            // The order lives in the query, so the page asked for carries none of its own.
            verify(lessonRepository).findDeliveryLessons(principal.organizationId(), null, LessonStatus.APPROVED, PageRequest.of(1, 100));
        }

        @Test
        void laterPageWithTheWeakEtagOfPage1_returnsTheRestUntilTheLessonsChange() {
            // A proxy that compresses page 1 hands the CLI the ETag as W/"v2-...".
            List<LessonDeliveryProjection> lessons = rows(LESSONS);
            givenLessons(lessons);
            String weak = "W/\"" + service.listForCheckout(principal, request(1, null, null)).etag() + "\"";

            LessonDelivery second = service.listForCheckout(principal, request(2, null, weak));
            lessons.add(0, row(LESSONS + 1));

            assertEquals(23, second.lessons().getNumberOfElements());
            ConflictException exception = assertThrows(ConflictException.class,
                    () -> service.listForCheckout(principal, request(2, null, weak)));
            assertEquals("SKL_VAL_017", exception.getErrorCode());
        }

        @Test
        void pagesOfAnyAmount_togetherHoldEveryLessonOnceInOrder() {
            givenLessons(rows(LESSONS));
            String etag = service.listForCheckout(principal, request(1, 10, null)).etag();

            List<String> delivered = new ArrayList<>();
            for (int number = 1; number <= 13; number++) {
                delivered.addAll(titles(service.listForCheckout(principal, request(number, 10, etag)).lessons()));
            }

            assertEquals(IntStream.rangeClosed(1, LESSONS).mapToObj(number -> "lesson " + number).toList(), delivered);
        }

        @Test
        void pageBeyondTheLast_isEmptyAndLastWithoutReadingAPage() {
            givenLessons(rows(3));
            String etag = LessonEtagHelper.pagedEtagOf(stateOf(rows(3)));

            Page<LessonDeliveryResponse> page = service.listForCheckout(principal, request(5, null, etag)).lessons();
            Page<LessonDeliveryResponse> farPage =
                    service.listForCheckout(principal, request(Integer.MAX_VALUE, null, etag)).lessons();

            assertTrue(page.isEmpty());
            assertTrue(page.isLast());
            assertEquals(3, page.getTotalElements());
            assertTrue(farPage.isEmpty());
            assertEquals(3, farPage.getTotalElements());
            verify(lessonRepository, never()).findDeliveryLessons(any(), any(), any(), any());
        }

        @Test
        void lessonAddedAfterPage1_throwsLessonsChanged() {
            List<LessonDeliveryProjection> lessons = rows(LESSONS);
            givenLessons(lessons);
            String etag = service.listForCheckout(principal, request(1, null, null)).etag();
            lessons.add(0, row(LESSONS + 1));

            ConflictException exception = assertThrows(ConflictException.class,
                    () -> service.listForCheckout(principal, request(2, null, etag)));

            assertEquals("SKL_VAL_017", exception.getErrorCode());
        }

        @Test
        void lessonDeletedAfterPage1_throwsLessonsChanged() {
            List<LessonDeliveryProjection> lessons = rows(LESSONS);
            givenLessons(lessons);
            String etag = service.listForCheckout(principal, request(1, null, null)).etag();
            lessons.remove(LESSONS - 1);

            ConflictException exception = assertThrows(ConflictException.class,
                    () -> service.listForCheckout(principal, request(2, null, etag)));

            assertEquals("SKL_VAL_017", exception.getErrorCode());
        }

        @Test
        void read_chargesNothing_becauseItsAdmissionCharged() {
            givenLessons(rows(3));

            service.listForCheckout(principal, request(1, null, null));

            verifyNoInteractions(lessonDeliveryRateLimiter);
        }
    }

    /**
     * What a request must pass before it asks for a place among the reads that run at once. Nothing
     * here touches the database, so a refusal costs no permit and no pooled connection.
     */
    @Nested
    class Admission {

        @Test
        void admitListForCheckout_laterPageWithoutEtag_isRefusedWithoutACharge() {
            ValidationException exception = assertThrows(ValidationException.class,
                    () -> service.admitListForCheckout(principal, request(2, null, null)));

            assertEquals("GEN_VAL_001", exception.getErrorCode());
            assertTrue(exception.getErrorValues().containsKey("etag"));
            verifyNoInteractions(lessonDeliveryRateLimiter, lessonRepository, repositoryQueryService);
        }

        @Test
        void admitListForCheckout_searchedLaterPageWithoutEtag_isAdmittedAndCharged() {
            service.admitListForCheckout(principal, searched(2, "flyway"));

            verify(lessonDeliveryRateLimiter).tryChargeRead(principal.tokenId());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
        }

        @Test
        void listForCheckout_searched_readsBySpecificationWithoutAnEtag() {
            when(repositoryQueryService.getRepositories(principal.organizationId())).thenReturn(List.of());
            when(lessonRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

            LessonDelivery delivery = service.listForCheckout(principal, searched(2, "flyway"));

            assertNull(delivery.etag());
            verify(lessonRepository, never()).findDeliveryState(any(), any(), any());
            verify(lessonRepository, never()).findDeliveryLessons(any(), any(), any(), any());
        }

        @Test
        void admitListForCheckout_unreadableSince_isRefusedWithoutACharge() {
            LessonDeliveryQueryRequest request = request(1, null, null);
            request.setSince("yesterday");

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> service.admitListForCheckout(principal, request));

            assertEquals("GEN_VAL_001", exception.getErrorCode());
            assertTrue(exception.getErrorValues().containsKey("since"));
            verifyNoInteractions(lessonDeliveryRateLimiter, lessonRepository, repositoryQueryService);
        }

        @Test
        void admitListForCheckout_laterPageWithEtag_isChargedWithoutTouchingTheDatabase() {
            service.admitListForCheckout(principal, request(2, null, "\"v2-" + "a".repeat(64) + "\""));

            verify(lessonDeliveryRateLimiter).tryChargeRead(principal.tokenId());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
        }

        @Test
        void admissions_runOutsideAnyTransaction() throws NoSuchMethodException {
            // A transaction of its own would take a pooled connection at its start, refused or not.
            Transactional list = LessonQueryServiceImpl.class.getMethod("admitListForCheckout",
                    MachinePrincipal.class, LessonDeliveryQueryRequest.class).getAnnotation(Transactional.class);

            assertEquals(Propagation.NOT_SUPPORTED, list.propagation());
        }
    }

    /**
     * The service refuses a page or a size out of range by itself, with the field and message of the
     * request check, so the page number it subtracts from never depends on that check alone.
     */
    @Nested
    class Paging {

        @Test
        void listForCheckout_pageBelowTheFirst_isRefusedBeforeAnyLookup() {
            for (int page : new int[] {0, -1, Integer.MIN_VALUE}) {
                ValidationException exception = assertThrows(ValidationException.class,
                        () -> service.listForCheckout(principal, request(page, null, null)));

                assertEquals("GEN_VAL_001", exception.getErrorCode());
                assertEquals(CommonConstant.PAGE_MIN_MESSAGE, exception.getErrorValues().get("page"));
            }
            verifyNoInteractions(repositoryQueryService);
            verify(lessonRepository, never()).findDeliveryState(any(), any(), any());
            verify(lessonRepository, never()).findDeliveryLessons(any(), any(), any(), any());
        }

        @Test
        void listForCheckout_amountOutOfRange_isRefusedBeforeAnyLookup() {
            ValidationException none = assertThrows(ValidationException.class,
                    () -> service.listForCheckout(principal, request(1, 0, null)));
            ValidationException tooMany = assertThrows(ValidationException.class,
                    () -> service.listForCheckout(principal, request(1, LessonConstant.DELIVERY_MAX_AMOUNT + 1, null)));

            assertEquals(CommonConstant.AMOUNT_MIN_MESSAGE, none.getErrorValues().get("amount"));
            assertEquals(LessonConstant.AMOUNT_MAX_MESSAGE, tooMany.getErrorValues().get("amount"));
            verifyNoInteractions(repositoryQueryService);
            verify(lessonRepository, never()).findDeliveryState(any(), any(), any());
        }

        @Test
        void listForCheckout_firstPageAndLargestAmount_areRead() {
            givenLessons(rows(3));

            Page<LessonDeliveryResponse> page = service.listForCheckout(principal,
                    request(LessonConstant.MIN_PAGE, LessonConstant.DELIVERY_MAX_AMOUNT, null)).lessons();

            assertEquals(3, page.getNumberOfElements());
            assertEquals(LessonConstant.DELIVERY_MAX_AMOUNT, page.getSize());
        }

        @Test
        void listLessons_pageOrAmountOutOfRange_isRefusedWithoutAQuery() {
            User user = User.builder().id(UUID.randomUUID()).build();
            LessonQueryRequest belowFirst = new LessonQueryRequest();
            belowFirst.setPage(0);
            LessonQueryRequest tooMany = new LessonQueryRequest();
            tooMany.setAmount(LessonConstant.LIST_MAX_AMOUNT + 1);

            ValidationException page = assertThrows(ValidationException.class,
                    () -> service.listLessons(user, principal.organizationId(), belowFirst));
            ValidationException amount = assertThrows(ValidationException.class,
                    () -> service.listLessons(user, principal.organizationId(), tooMany));

            assertEquals("GEN_VAL_001", page.getErrorCode());
            assertEquals(CommonConstant.PAGE_MIN_MESSAGE, page.getErrorValues().get("page"));
            assertEquals(LessonConstant.AMOUNT_MAX_MESSAGE, amount.getErrorValues().get("amount"));
            verify(lessonRepository, never()).findAll(any(Specification.class), any(Pageable.class));
        }
    }

    @Nested
    class RateLimit {

        @Test
        void admitListForCheckout_withinTheBudget_chargesOneReadToTheTokenItsUserAndItsOrganization() {
            service.admitListForCheckout(principal, request(1, null, null));

            InOrder charges = inOrder(lessonDeliveryRateLimiter);
            charges.verify(lessonDeliveryRateLimiter).tryChargeRead(principal.tokenId());
            charges.verify(lessonDeliveryRateLimiter).tryChargeUserRead(principal.userId());
            charges.verify(lessonDeliveryRateLimiter).tryChargeOrganizationRead(principal.organizationId());
        }

        @Test
        void admitListForCheckout_userOverTheBudget_throwsTooManyRequestsWithoutDetails() {
            when(lessonDeliveryRateLimiter.tryChargeUserRead(principal.userId())).thenReturn(Optional.of(WAIT));

            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitListForCheckout(principal, request(1, null, null)));

            assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatusCode());
            assertEquals("SKL_SEC_004", exception.getErrorCode());
            assertNull(exception.getErrorValues());
            assertEquals(WAIT, exception.getRetryAfter());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
            // A read the person may not make costs their colleagues nothing.
            verify(lessonDeliveryRateLimiter, never()).tryChargeOrganizationRead(any());
        }

        @Test
        void admitListForCheckout_searchedUserOverTheBudget_throwsTooManyRequestsWithoutDetails() {
            when(lessonDeliveryRateLimiter.tryChargeUserRead(principal.userId())).thenReturn(Optional.of(WAIT));

            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitListForCheckout(principal, searched(1, "flyway")));

            assertEquals("SKL_SEC_004", exception.getErrorCode());
            assertNull(exception.getErrorValues());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
            verify(lessonDeliveryRateLimiter, never()).tryChargeOrganizationRead(any());
        }

        @Test
        void admitListForCheckout_tokenOverTheBudget_throwsTooManyRequests() {
            when(lessonDeliveryRateLimiter.tryChargeRead(principal.tokenId())).thenReturn(Optional.of(WAIT));

            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitListForCheckout(principal, request(1, null, null)));

            assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatusCode());
            assertEquals("SKL_SEC_004", exception.getErrorCode());
            assertNull(exception.getErrorValues());
            assertEquals(WAIT, exception.getRetryAfter());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
            // A read the token may not make costs its colleagues nothing.
            verify(lessonDeliveryRateLimiter, never()).tryChargeUserRead(any());
            verify(lessonDeliveryRateLimiter, never()).tryChargeOrganizationRead(any());
        }

        @Test
        void admitListForCheckout_organizationOverTheBudget_throwsTooManyRequestsWithoutDetails() {
            when(lessonDeliveryRateLimiter.tryChargeOrganizationRead(principal.organizationId())).thenReturn(Optional.of(WAIT));

            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitListForCheckout(principal, request(1, null, null)));

            assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatusCode());
            assertEquals("SKL_SEC_004", exception.getErrorCode());
            assertNull(exception.getErrorValues());
            assertEquals(WAIT, exception.getRetryAfter());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
        }

        @Test
        void admitListForCheckout_searchedOrganizationOverTheBudget_throwsTooManyRequestsWithoutDetails() {
            when(lessonDeliveryRateLimiter.tryChargeOrganizationRead(principal.organizationId())).thenReturn(Optional.of(WAIT));

            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitListForCheckout(principal, searched(1, "flyway")));

            assertEquals("SKL_SEC_004", exception.getErrorCode());
            assertNull(exception.getErrorValues());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
        }

        @Test
        void admitListForCheckout_searchedTokenOverTheBudget_throwsTooManyRequests() {
            when(lessonDeliveryRateLimiter.tryChargeRead(principal.tokenId())).thenReturn(Optional.of(WAIT));

            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitListForCheckout(principal, searched(1, "flyway")));

            assertEquals("SKL_SEC_004", exception.getErrorCode());
            assertNull(exception.getErrorValues());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
        }
    }

    /**
     * A page of the web list or its filter options is charged before it asks for a place, to the
     * budgets of the member and of the organization, which the reads of the CLI share.
     */
    @Nested
    class WebRateLimit {

        private final User user = User.builder().id(UUID.randomUUID()).build();
        private final UUID organizationId = UUID.randomUUID();

        @Test
        void admitRead_withinTheBudget_chargesOneReadToTheMemberAndThenTheOrganization() {
            when(lessonDeliveryRateLimiter.tryChargeUserRead(user.getId())).thenReturn(Optional.empty());
            when(lessonDeliveryRateLimiter.tryChargeOrganizationRead(organizationId)).thenReturn(Optional.empty());

            service.admitRead(user, organizationId);

            InOrder charges = inOrder(lessonDeliveryRateLimiter);
            charges.verify(lessonDeliveryRateLimiter).tryChargeUserRead(user.getId());
            charges.verify(lessonDeliveryRateLimiter).tryChargeOrganizationRead(organizationId);
            verify(lessonDeliveryRateLimiter, never()).tryChargeRead(any());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
        }

        @Test
        void admitRead_memberOverTheBudget_throwsTooManyRequestsWithoutDetailsAndChargesNoOrganization() {
            when(lessonDeliveryRateLimiter.tryChargeUserRead(user.getId())).thenReturn(Optional.of(WAIT));

            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitRead(user, organizationId));

            assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatusCode());
            assertEquals("SKL_SEC_004", exception.getErrorCode());
            assertNull(exception.getErrorValues());
            assertEquals(WAIT, exception.getRetryAfter());
            // A read the person may not make costs their colleagues nothing.
            verify(lessonDeliveryRateLimiter, never()).tryChargeOrganizationRead(any());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
        }

        @Test
        void admitRead_organizationOverTheBudget_throwsTooManyRequestsWithoutDetails() {
            when(lessonDeliveryRateLimiter.tryChargeUserRead(user.getId())).thenReturn(Optional.empty());
            when(lessonDeliveryRateLimiter.tryChargeOrganizationRead(organizationId)).thenReturn(Optional.of(WAIT));

            TooManyRequestsException exception = assertThrows(TooManyRequestsException.class,
                    () -> service.admitRead(user, organizationId));

            assertEquals("SKL_SEC_004", exception.getErrorCode());
            assertNull(exception.getErrorValues());
            assertEquals(WAIT, exception.getRetryAfter());
            verifyNoInteractions(lessonRepository, repositoryQueryService);
        }

        @Test
        void admitRead_runsOutsideAnyTransaction() throws NoSuchMethodException {
            // A transaction of its own would take a pooled connection at its start, refused or not.
            Transactional admission = LessonQueryServiceImpl.class.getMethod("admitRead", User.class, UUID.class)
                    .getAnnotation(Transactional.class);

            assertEquals(Propagation.NOT_SUPPORTED, admission.propagation());
        }
    }

    @Nested
    class EtagMatching {

        @Test
        void matches_quotedOrBare_compareTheValue() {
            String etag = LessonEtagHelper.pagedEtagOf(stateOf(rows(2)));

            assertTrue(LessonEtagHelper.matches(etag, etag));
            assertTrue(LessonEtagHelper.matches("\"" + etag + "\"", etag));
            assertFalse(LessonEtagHelper.matches("\"" + LessonEtagHelper.pagedEtagOf(stateOf(rows(3))) + "\"", etag));
        }

        @Test
        void matches_weak_comparesTheValueButKeepsTheForm() {
            LessonDeliveryStateProjection state = stateOf(rows(2));
            String paged = LessonEtagHelper.pagedEtagOf(state);

            assertTrue(LessonEtagHelper.matches("W/\"" + paged + "\"", paged));
            assertFalse(LessonEtagHelper.matches("W/\"" + LessonEtagHelper.pagedEtagOf(stateOf(rows(3))) + "\"", paged));
            // The same digest under the unpaged form still names another answer.
            assertFalse(LessonEtagHelper.matches("W/\"" + LessonEtagHelper.unpagedEtagOf(state) + "\"", paged));
        }

        @Test
        void pagedAndUnpagedEtagOf_carryTheirForms_soAnEtagOfTheEarlierFormMatchesNeither() {
            LessonDeliveryStateProjection state = stateOf(rows(2));
            String paged = LessonEtagHelper.pagedEtagOf(state);
            String unpaged = LessonEtagHelper.unpagedEtagOf(state);

            assertTrue(paged.matches("v2-[0-9a-f]{64}"), paged);
            assertTrue(unpaged.matches("v2u-[0-9a-f]{64}"), unpaged);
            // The earlier form was the bare 64 hex digest: even the same digest no longer matches.
            assertFalse(LessonEtagHelper.matches("\"" + state.getDigest() + "\"", paged));
            assertFalse(LessonEtagHelper.matches("\"" + state.getDigest() + "\"", unpaged));
        }
    }

    @Nested
    class ReadTimeLimit {

        @Test
        void lists_endAtTheReadTimeLimit() throws NoSuchMethodException {
            Transactional list = transactionOf(LessonQueryServiceImpl.class.getMethod("listForCheckout",
                    MachinePrincipal.class, LessonDeliveryQueryRequest.class));
            Transactional webList = transactionOf(LessonQueryServiceImpl.class.getMethod("listLessons",
                    User.class, UUID.class, LessonQueryRequest.class));

            assertEquals(LessonConstant.DELIVERY_READ_TIMEOUT_SECONDS, list.timeout());
            assertEquals(LessonConstant.DELIVERY_READ_TIMEOUT_SECONDS, webList.timeout());
            // The list keeps the one snapshot that pairs a page with its ETag.
            assertEquals(Isolation.REPEATABLE_READ, list.isolation());
            assertTrue(list.readOnly() && webList.readOnly());
        }

        @Test
        void statementTimeout_isTheReadTimeLimitInPostgresUnits() {
            assertEquals(LessonConstant.DELIVERY_READ_TIMEOUT_SECONDS + "s", LessonConstant.DELIVERY_STATEMENT_TIMEOUT);
        }

        @Test
        void listForCheckout_limitsTheStatementTimeBeforeItsFirstQuery() {
            givenLessons(rows(3));

            service.listForCheckout(principal, request(1, null, null));

            InOrder statements = inOrder(lessonRepository, repositoryQueryService);
            statements.verify(lessonRepository).limitStatementTime(LessonConstant.DELIVERY_STATEMENT_TIMEOUT);
            statements.verify(repositoryQueryService).getRepositories(principal.organizationId());
            statements.verify(lessonRepository).findDeliveryState(principal.organizationId(), null, "APPROVED");
            statements.verify(lessonRepository).findDeliveryLessons(eq(principal.organizationId()), eq(null), eq(LessonStatus.APPROVED), any());
        }

        @Test
        void listForCheckout_searched_limitsTheStatementTimeBeforeItsFirstQuery() {
            when(repositoryQueryService.getRepositories(principal.organizationId())).thenReturn(List.of());
            when(lessonRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

            service.listForCheckout(principal, searched(null, "deploy"));

            InOrder statements = inOrder(lessonRepository, repositoryQueryService);
            statements.verify(lessonRepository).limitStatementTime(LessonConstant.DELIVERY_STATEMENT_TIMEOUT);
            statements.verify(repositoryQueryService).getRepositories(principal.organizationId());
            statements.verify(lessonRepository).findAll(any(Specification.class), any(Pageable.class));
        }

        @Test
        void listLessons_limitsTheStatementTimeBeforeItsFirstQueryAndPassesTheCancelOn() {
            // Arrange: PostgreSQL cancels the page at the statement limit (SQLSTATE 57014).
            QueryTimeoutException cancel = new QueryTimeoutException("canceling statement due to statement timeout");
            when(lessonRepository.findAll(any(Specification.class), any(Pageable.class))).thenThrow(cancel);
            User user = User.builder().id(UUID.randomUUID()).build();

            // Act: the cancel reaches the handler, which answers 503 GEN_UPS_004.
            QueryTimeoutException thrown = assertThrows(QueryTimeoutException.class,
                    () -> service.listLessons(user, principal.organizationId(), new LessonQueryRequest()));

            // Assert
            assertEquals(cancel, thrown);
            InOrder statements = inOrder(lessonRepository);
            statements.verify(lessonRepository).limitStatementTime(LessonConstant.DELIVERY_STATEMENT_TIMEOUT);
            statements.verify(lessonRepository).findAll(any(Specification.class), any(Pageable.class));
        }

        @Test
        void getFilters_endsAtTheReadTimeLimit() throws NoSuchMethodException {
            Transactional filters = transactionOf(LessonQueryServiceImpl.class.getMethod("getFilters", UUID.class));

            assertEquals(LessonConstant.DELIVERY_READ_TIMEOUT_SECONDS, filters.timeout());
            assertTrue(filters.readOnly());
        }

        @Test
        void getFilters_limitsTheStatementTimeBeforeItsFirstQueryAndPassesTheCancelOn() {
            QueryTimeoutException cancel = new QueryTimeoutException("canceling statement due to statement timeout");
            when(lessonRepository.findDistinctUserIds(principal.organizationId())).thenThrow(cancel);

            QueryTimeoutException thrown = assertThrows(QueryTimeoutException.class,
                    () -> service.getFilters(principal.organizationId()));

            assertEquals(cancel, thrown);
            InOrder statements = inOrder(lessonRepository);
            statements.verify(lessonRepository).limitStatementTime(LessonConstant.DELIVERY_STATEMENT_TIMEOUT);
            statements.verify(lessonRepository).findDistinctUserIds(principal.organizationId());
        }

        private static Transactional transactionOf(Method method) {
            Transactional transactional = method.getAnnotation(Transactional.class);
            assertTrue(transactional != null, method.getName() + " has a transaction of its own");
            return transactional;
        }
    }

    @Nested
    @DisplayName("Session data below ADMIN")
    class SessionVisibility {

        private final UUID organizationId = UUID.randomUUID();
        private final User member = User.builder().id(UUID.randomUUID()).build();
        private final UUID ownedAgentId = UUID.randomUUID();
        private final UUID colleagueId = UUID.randomUUID();
        private final SessionReaderInternal memberReader =
                new SessionReaderInternal(false, Set.of(member.getId(), ownedAgentId));
        private final SessionReaderInternal adminReader = new SessionReaderInternal(true, Set.of(UUID.randomUUID()));

        private Lesson lessonOf(UUID userId, String claudeSessionId) {
            return Lesson.builder().id(UUID.randomUUID()).title("Rule").body("Body").organizationId(organizationId)
                    .userId(userId).claudeSessionId(claudeSessionId).status(LessonStatus.APPROVED).build();
        }

        private Session sessionOf(UUID userId, String sessionId) {
            return Session.builder().id(UUID.randomUUID()).sessionId(sessionId).userId(userId).build();
        }

        private LessonEvidence evidenceOf(UUID userId, LessonEvidenceSource source, String claudeSessionId) {
            return LessonEvidence.builder().id(UUID.randomUUID()).lessonId(UUID.randomUUID()).userId(userId)
                    .kind(LessonEvidenceKind.RECURRENCE).source(source).url("https://example.com/e").excerpt("Excerpt")
                    .claudeSessionId(claudeSessionId).build();
        }

        private void givenReader(SessionReaderInternal reader) {
            when(sessionQueryService.getReader(member, organizationId)).thenReturn(reader);
        }

        private void givenKnownSession(String sessionId, Session session) {
            when(sessionQueryService.findEntityBySessionId(organizationId, sessionId)).thenReturn(Optional.of(session));
        }

        private void givenLessonSessions(String sessionId, Map<String, Session> sessions) {
            when(sessionQueryService.findEntitiesBySessionIds(organizationId, Set.of(sessionId))).thenReturn(sessions);
        }

        private LessonDetailResponse detailOf(Lesson lesson, List<LessonEvidence> evidence) {
            when(lessonRepository.findByIdAndOrganizationId(lesson.getId(), organizationId)).thenReturn(Optional.of(lesson));
            when(lessonEvidenceRepository.findTop50ByLessonIdOrderByCreatedAtDescIdDesc(lesson.getId())).thenReturn(evidence);
            return service.getLesson(member, organizationId, lesson.getId());
        }

        private Page<LessonListResponse> listOf(Lesson lesson, Session session) {
            when(lessonRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(lesson)));
            when(sessionQueryService.findEntitiesBySessionIds(eq(organizationId), any()))
                    .thenReturn(session == null ? Map.of() : Map.of(session.getSessionId(), session));
            return service.listLessons(member, organizationId, new LessonQueryRequest());
        }

        @Nested
        @DisplayName("getLesson")
        class GetLesson {

            @Test
            @DisplayName("A member does not see the session of a colleague's lesson")
            void colleaguesSession_isHiddenFromAMember() {
                // Arrange
                givenReader(memberReader);
                Lesson lesson = lessonOf(colleagueId, "claude-1");
                givenLessonSessions("claude-1", Map.of("claude-1", sessionOf(colleagueId, "claude-1")));

                // Act
                LessonDetailResponse response = detailOf(lesson, List.of());

                // Assert
                assertNull(response.session());
                assertNull(response.claudeSessionId());
            }

            @Test
            @DisplayName("A member sees the session of their own lesson")
            void ownSession_isShownToAMember() {
                // Arrange
                givenReader(memberReader);
                Lesson lesson = lessonOf(member.getId(), "claude-2");
                givenLessonSessions("claude-2", Map.of("claude-2", sessionOf(member.getId(), "claude-2")));

                // Act
                LessonDetailResponse response = detailOf(lesson, List.of());

                // Assert
                assertNotNull(response.session());
                assertEquals("claude-2", response.session().sessionId());
                assertEquals("claude-2", response.claudeSessionId());
            }

            @Test
            @DisplayName("A member sees the session of an agent they own")
            void ownedAgentsSession_isShownToAMember() {
                // Arrange
                givenReader(memberReader);
                Lesson lesson = lessonOf(ownedAgentId, "claude-3");
                givenLessonSessions("claude-3", Map.of("claude-3", sessionOf(ownedAgentId, "claude-3")));

                // Act
                LessonDetailResponse response = detailOf(lesson, List.of());

                // Assert
                assertNotNull(response.session());
                assertEquals("claude-3", response.claudeSessionId());
            }

            @Test
            @DisplayName("A session Skills does not know follows the lesson's author")
            void unknownSession_followsTheLessonsAuthor() {
                // Arrange
                givenReader(memberReader);
                Lesson colleaguesLesson = lessonOf(colleagueId, "claude-4");
                Lesson ownLesson = lessonOf(member.getId(), "claude-5");
                givenLessonSessions("claude-4", Map.of());
                givenLessonSessions("claude-5", Map.of());

                // Act
                LessonDetailResponse colleagues = detailOf(colleaguesLesson, List.of());
                LessonDetailResponse own = detailOf(ownLesson, List.of());

                // Assert
                assertNull(colleagues.claudeSessionId());
                assertEquals("claude-5", own.claudeSessionId());
                assertNull(own.session());
            }

            @Test
            @DisplayName("An ADMIN or OWNER sees the session of every lesson")
            void adminReader_seesEverySession() {
                // Arrange
                givenReader(adminReader);
                Lesson lesson = lessonOf(colleagueId, "claude-6");
                givenLessonSessions("claude-6", Map.of("claude-6", sessionOf(colleagueId, "claude-6")));

                // Act
                LessonDetailResponse response = detailOf(lesson, List.of());

                // Assert
                assertNotNull(response.session());
                assertEquals("claude-6", response.claudeSessionId());
            }

            @Test
            @DisplayName("A member loses a colleague's HUMAN_CORRECTION items and the session ids of the other items")
            void colleaguesEvidence_hidesHumanCorrectionsAndSessionIds() {
                // Arrange
                givenReader(memberReader);
                Lesson lesson = lessonOf(member.getId(), null);
                LessonEvidence colleaguesCorrection = evidenceOf(colleagueId, LessonEvidenceSource.HUMAN_CORRECTION, "claude-7");
                LessonEvidence colleaguesReview = evidenceOf(colleagueId, LessonEvidenceSource.PR_REVIEW, "claude-8");
                LessonEvidence ownCorrection = evidenceOf(member.getId(), LessonEvidenceSource.HUMAN_CORRECTION, "claude-9");
                LessonEvidence agentsCorrection = evidenceOf(ownedAgentId, LessonEvidenceSource.HUMAN_CORRECTION, "claude-10");

                // Act
                LessonDetailResponse response = detailOf(lesson,
                        List.of(colleaguesCorrection, colleaguesReview, ownCorrection, agentsCorrection));

                // Assert
                List<LessonEvidenceResponse> evidence = response.evidence();
                assertEquals(3, evidence.size());
                assertEquals(colleaguesReview.getId(), evidence.get(0).id());
                assertNull(evidence.get(0).claudeSessionId());
                assertEquals("claude-9", evidence.get(1).claudeSessionId());
                assertEquals("claude-10", evidence.get(2).claudeSessionId());
            }

            @Test
            @DisplayName("An ADMIN or OWNER sees every evidence item with its session id")
            void adminReader_seesEveryEvidenceItem() {
                // Arrange
                givenReader(adminReader);
                Lesson lesson = lessonOf(colleagueId, null);
                LessonEvidence correction = evidenceOf(colleagueId, LessonEvidenceSource.HUMAN_CORRECTION, "claude-11");

                // Act
                LessonDetailResponse response = detailOf(lesson, List.of(correction));

                // Assert
                assertEquals(1, response.evidence().size());
                assertEquals("claude-11", response.evidence().get(0).claudeSessionId());
            }
        }

        @Nested
        @DisplayName("listLessons")
        class ListLessons {

            @Test
            @DisplayName("The list names the lesson's user with whether it is a person or an agent")
            void lessonOfAnAgent_namesTheUserAsAnAgent() {
                // Arrange
                givenReader(memberReader);
                Lesson lesson = lessonOf(ownedAgentId, "claude-16");
                when(skillsUserQueryService.getDisplayNamesIncludingDeleted(eq(organizationId), any()))
                        .thenReturn(Map.of(ownedAgentId, "Scout"));
                when(skillsUserQueryService.getKinds(organizationId, Set.of(ownedAgentId)))
                        .thenReturn(Map.of(ownedAgentId, UserKind.AGENT));

                // Act
                LessonListResponse row = listOf(lesson, null).getContent().get(0);

                // Assert
                assertEquals("Scout", row.user().name());
                assertEquals(UserKind.AGENT, row.user().userKind());
            }

            @Test
            @DisplayName("A member does not see the session of a colleague's lesson in the list")
            void colleaguesSession_isHiddenInTheList() {
                // Arrange
                givenReader(memberReader);
                Lesson lesson = lessonOf(colleagueId, "claude-12");

                // Act
                LessonListResponse row = listOf(lesson, sessionOf(colleagueId, "claude-12")).getContent().get(0);

                // Assert
                assertNull(row.session());
                assertNull(row.claudeSessionId());
            }

            @Test
            @DisplayName("A member sees their own session and an owned agent's in the list")
            void ownAndOwnedAgentsSessions_areShownInTheList() {
                // Arrange
                givenReader(memberReader);
                Lesson lesson = lessonOf(ownedAgentId, "claude-13");

                // Act
                LessonListResponse row = listOf(lesson, sessionOf(ownedAgentId, "claude-13")).getContent().get(0);

                // Assert
                assertNotNull(row.session());
                assertEquals("claude-13", row.claudeSessionId());
            }

            @Test
            @DisplayName("An ADMIN or OWNER sees every session in the list")
            void adminReader_seesEverySessionInTheList() {
                // Arrange
                givenReader(adminReader);
                Lesson lesson = lessonOf(colleagueId, "claude-14");

                // Act
                LessonListResponse row = listOf(lesson, sessionOf(colleagueId, "claude-14")).getContent().get(0);

                // Assert
                assertNotNull(row.session());
                assertEquals("claude-14", row.claudeSessionId());
            }

            @Test
            @DisplayName("A member filtering by a colleague's session gets an empty page without a lesson query")
            void sessionFilterOfAColleague_givesAnEmptyPage() {
                // Arrange
                givenReader(memberReader);
                givenKnownSession("claude-15", sessionOf(colleagueId, "claude-15"));
                LessonQueryRequest request = new LessonQueryRequest();
                request.setSessionId("claude-15");

                // Act
                Page<LessonListResponse> page = service.listLessons(member, organizationId, request);

                // Assert
                assertEquals(0, page.getTotalElements());
                verify(lessonRepository, never()).findAll(any(Specification.class), any(Pageable.class));
            }

            @Test
            @DisplayName("A member filtering by an unknown session gets an empty page without a lesson query")
            void sessionFilterOfAnUnknownSession_givesAnEmptyPage() {
                // Arrange
                givenReader(memberReader);
                when(sessionQueryService.findEntityBySessionId(organizationId, "claude-16")).thenReturn(Optional.empty());
                LessonQueryRequest request = new LessonQueryRequest();
                request.setSessionId("claude-16");

                // Act
                Page<LessonListResponse> page = service.listLessons(member, organizationId, request);

                // Assert
                assertEquals(0, page.getTotalElements());
                verify(lessonRepository, never()).findAll(any(Specification.class), any(Pageable.class));
            }

            @Test
            @DisplayName("A member filtering by their own or an owned agent's session gets the lessons")
            void sessionFilterOfAReadableSession_queriesLessons() {
                // Arrange
                givenReader(memberReader);
                givenKnownSession("claude-17", sessionOf(ownedAgentId, "claude-17"));
                when(lessonRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());
                LessonQueryRequest request = new LessonQueryRequest();
                request.setSessionId("claude-17");

                // Act
                service.listLessons(member, organizationId, request);

                // Assert
                verify(lessonRepository).findAll(any(Specification.class), any(Pageable.class));
            }

            @Test
            @DisplayName("An ADMIN or OWNER filters by any session id, known or not, without a session lookup")
            void sessionFilterOfAnAdmin_isNotChecked() {
                // Arrange
                givenReader(adminReader);
                when(lessonRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());
                LessonQueryRequest request = new LessonQueryRequest();
                request.setSessionId("claude-18");

                // Act
                service.listLessons(member, organizationId, request);

                // Assert
                verify(lessonRepository).findAll(any(Specification.class), any(Pageable.class));
                verify(sessionQueryService, never()).findEntityBySessionId(any(), any());
            }
        }
    }
}
