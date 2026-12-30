package com.korur.oba.apps.otak.fact.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.exception.ExceptionDomainOtakError;
import com.korur.oba.apps.otak.fact.dto.request.FactQueryRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionPublicResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.apps.otak.fact.mapper.FactMapper;
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.apps.otak.fact.specification.FactSpecification;
import com.korur.oba.apps.otak.fact.validator.FactValidator;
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
 * Tests that a read returns the valid version of a fact, that the list gives each fact its own versions, and that a
 * refused read returns nothing.
 *
 * Bigger picture:
 * Only the read for public content asks whether the version is public. Asking it in the other read would hide internal
 * facts from members and agents; leaving it out here would let them out of the organization. The list shows texts that
 * may not be stated as true, so an agent must be stopped before any fact is read.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
class FactQueryServiceImplUnitTest {

    private static final String KEY = "SAMPLE-KEY-A";

    private final UUID organizationId = UUID.randomUUID();
    private final Fact fact = Fact.builder().id(UUID.randomUUID()).build();
    private final User user = User.builder().id(UUID.randomUUID()).build();
    private final FactQueryRequest request = new FactQueryRequest();
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-04T23:30:00Z"), ZoneOffset.UTC);

    @Mock private FactRepository factRepository;
    @Mock private FactVersionRepository factVersionRepository;
    @Mock private FactMapper factMapper;
    @Mock private FactValidator factValidator;
    @Mock private AgentValidator agentValidator;
    @Mock private SortResolver sortResolver;
    @Mock private LoggingService loggingService;

    private FactQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new FactQueryServiceImpl(factRepository, factVersionRepository, factMapper, factValidator,
                agentValidator, sortResolver, clock, loggingService);
    }

    // The key has a fact, whose approved version has not ended and has this visibility.
    private FactVersion aValidVersion(FactVisibility visibility) {
        FactVersion version = FactVersion.builder().id(UUID.randomUUID()).fact(fact).versionNumber(1)
                .status(FactStatus.APPROVED).visibility(visibility).build();
        when(factValidator.ensureFactExists(organizationId, KEY)).thenReturn(fact);
        when(factValidator.ensureValidVersion(organizationId, fact.getId())).thenReturn(version);
        return version;
    }

    // The reader gets the version back as this answer.
    private FactVersionResponse anAnswerFor(FactVersion version) {
        FactVersionResponse versionAnswer = FactVersionResponse.builder().id(version.getId()).build();
        when(factMapper.toVersionResponse(version)).thenReturn(versionAnswer);
        return versionAnswer;
    }

    // The organization has no fact with the key.
    private NotFoundException anUnknownKeyRefusal() {
        NotFoundException refusal = new NotFoundException(ExceptionDomainOtakError.NOT_FACT_FOUND);
        when(factValidator.ensureFactExists(organizationId, KEY)).thenThrow(refusal);
        return refusal;
    }

    // The key has a fact, but none of its versions is valid today.
    private NotFoundException aNoValidVersionRefusal() {
        NotFoundException refusal = new NotFoundException(ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND);
        when(factValidator.ensureFactExists(organizationId, KEY)).thenReturn(fact);
        when(factValidator.ensureValidVersion(organizationId, fact.getId())).thenThrow(refusal);
        return refusal;
    }

    // A stored version of this fact with this number.
    private FactVersion aVersionOf(Fact versionedFact, int versionNumber) {
        return FactVersion.builder().id(UUID.randomUUID()).fact(versionedFact).versionNumber(versionNumber).build();
    }

    // The organization has this many facts, and the requested page holds these.
    private void aPageOfFacts(Pageable pageable, List<Fact> facts, long totalFacts) {
        when(sortResolver.toPageable(request)).thenReturn(pageable);
        when(factRepository.findAll(ArgumentMatchers.<Specification<Fact>>any(), eq(pageable)))
                .thenReturn(new PageImpl<>(facts, pageable, totalFacts));
    }

    @Nested
    @DisplayName("Reading the valid version of a fact")
    class GetValid {

        @Test
        @DisplayName("Members and agents get the valid version, also when it is internal")
        void internalVersion_isReturnedWithoutAskingWhetherItIsPublic() {
            // Arrange: the valid version is internal.
            FactVersion version = aValidVersion(FactVisibility.INTERNAL);
            FactVersionResponse versionAnswer = anAnswerFor(version);

            // Act: the fact is read by its key.
            FactVersionResponse answer = service.getValid(organizationId, KEY);

            // Assert: the reader gets the version, and nothing asked whether it is public.
            assertThat(answer).isSameAs(versionAnswer);
            verify(factValidator, never()).ensurePublic(any());
        }

        @Test
        @DisplayName("An unknown key is refused, and nothing is mapped")
        void unknownKey_isRefusedWithoutMapping() {
            // Arrange: the organization has no fact with the key.
            NotFoundException refusal = anUnknownKeyRefusal();
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValid(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }

        @Test
        @DisplayName("A fact without a valid version is refused, and nothing is mapped")
        void noValidVersion_isRefusedWithoutMapping() {
            // Arrange: no version of the fact is valid today.
            NotFoundException refusal = aNoValidVersionRefusal();
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValid(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }
    }

    @Nested
    @DisplayName("Reading the valid version of a fact for public content")
    class GetValidPublic {

        @Test
        @DisplayName("A public version is returned once it is known to be public")
        void publicVersion_isCheckedAndThenReturned() {
            // Arrange
            // The valid version is public.
            FactVersion version = aValidVersion(FactVisibility.PUBLIC);
            // It has an answer for public content, which holds no source.
            FactVersionPublicResponse publicAnswer = FactVersionPublicResponse.builder().id(version.getId()).build();
            when(factMapper.toVersionPublicResponse(version)).thenReturn(publicAnswer);

            // Act: the fact is read for public content.
            FactVersionPublicResponse answer = service.getValidPublic(organizationId, KEY);

            // Assert: the reader gets the answer for public content, and the version was checked before it was mapped.
            assertThat(answer).isSameAs(publicAnswer);
            InOrder steps = inOrder(factValidator, factMapper);
            steps.verify(factValidator).ensurePublic(version);
            steps.verify(factMapper).toVersionPublicResponse(version);
        }

        @Test
        @DisplayName("An internal version is refused, and nothing is mapped")
        void internalVersion_isRefusedWithoutMapping() {
            // Arrange: the valid version is internal.
            FactVersion version = aValidVersion(FactVisibility.INTERNAL);
            NotFoundException refusal = new NotFoundException(ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND);
            doThrow(refusal).when(factValidator).ensurePublic(version);
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValidPublic(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }

        @Test
        @DisplayName("An unknown key is refused, and nothing is mapped")
        void unknownKey_isRefusedWithoutMapping() {
            // Arrange: the organization has no fact with the key.
            NotFoundException refusal = anUnknownKeyRefusal();
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValidPublic(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }

        @Test
        @DisplayName("A fact without a valid version is refused, and nothing is mapped")
        void noValidVersion_isRefusedWithoutMapping() {
            // Arrange: no version of the fact is valid today.
            NotFoundException refusal = aNoValidVersionRefusal();
            // Act and assert: the reader gets the refusal, and no version is mapped.
            assertThatThrownBy(() -> service.getValidPublic(organizationId, KEY)).isSameAs(refusal);
            verifyNoInteractions(factMapper);
        }
    }

    @Nested
    @DisplayName("Listing the facts of an organization with their versions")
    class ListFacts {

        @Test
        @DisplayName("Each fact on the page shows only its own versions, newest first, and the total counts all facts")
        void mixedVersions_areShownUnderTheirOwnFactInPageOrder() {
            // Arrange
            // The second page holds two of the seven facts of the organization.
            Fact firstFact = Fact.builder().id(UUID.randomUUID()).build();
            Fact secondFact = Fact.builder().id(UUID.randomUUID()).build();
            Pageable secondPage = PageRequest.of(1, 2);
            aPageOfFacts(secondPage, List.of(firstFact, secondFact), 7);
            // The versions of both facts come mixed, and the first one belongs to the second fact.
            FactVersion secondFactNewest = aVersionOf(secondFact, 3);
            FactVersion firstFactNewest = aVersionOf(firstFact, 2);
            FactVersion secondFactOldest = aVersionOf(secondFact, 1);
            FactVersion firstFactOldest = aVersionOf(firstFact, 1);
            when(factVersionRepository.findByOrganizationIdAndFactIdIn(organizationId,
                    Set.of(firstFact.getId(), secondFact.getId())))
                    .thenReturn(List.of(secondFactNewest, firstFactNewest, secondFactOldest, firstFactOldest));
            // The mapper gets each fact with only its own versions, newest first.
            FactListResponse firstAnswer = FactListResponse.builder().id(firstFact.getId()).build();
            FactListResponse secondAnswer = FactListResponse.builder().id(secondFact.getId()).build();
            when(factMapper.toListResponses(organizationId, List.of(firstFact, secondFact), Map.of(
                    firstFact.getId(), List.of(firstFactNewest, firstFactOldest),
                    secondFact.getId(), List.of(secondFactNewest, secondFactOldest))))
                    .thenReturn(List.of(firstAnswer, secondAnswer));

            // Act: a member opens the second page.
            Page<FactListResponse> factList = service.list(organizationId, user, request);

            // Assert: the facts keep the order of the page, and the page and its total are those of the facts.
            assertThat(factList.getContent()).containsExactly(firstAnswer, secondAnswer);
            assertThat(factList.getPageable()).isEqualTo(secondPage);
            assertThat(factList.getTotalElements()).isEqualTo(7);
        }

        @Test
        @DisplayName("A fact without versions is still shown, with an empty history, beside a fact that has one")
        void factWithoutVersions_isShownWithAnEmptyHistory() {
            // Arrange
            // The page holds two facts.
            Fact factWithVersion = Fact.builder().id(UUID.randomUUID()).build();
            Fact factWithoutVersion = Fact.builder().id(UUID.randomUUID()).build();
            aPageOfFacts(PageRequest.of(0, 25), List.of(factWithVersion, factWithoutVersion), 2);
            // Only the first one has a version.
            FactVersion onlyVersion = aVersionOf(factWithVersion, 1);
            when(factVersionRepository.findByOrganizationIdAndFactIdIn(organizationId,
                    Set.of(factWithVersion.getId(), factWithoutVersion.getId())))
                    .thenReturn(List.of(onlyVersion));
            // The mapper gets an empty history for the other one, not a missing one.
            FactListResponse answerWithVersion = FactListResponse.builder().id(factWithVersion.getId()).build();
            FactListResponse answerWithoutVersion = FactListResponse.builder().id(factWithoutVersion.getId()).build();
            when(factMapper.toListResponses(organizationId, List.of(factWithVersion, factWithoutVersion), Map.of(
                    factWithVersion.getId(), List.of(onlyVersion), factWithoutVersion.getId(), List.of())))
                    .thenReturn(List.of(answerWithVersion, answerWithoutVersion));

            // Act: a member opens the first page.
            Page<FactListResponse> factList = service.list(organizationId, user, request);

            // Assert: both facts are shown.
            assertThat(factList.getContent()).containsExactly(answerWithVersion, answerWithoutVersion);
        }

        @Test
        @DisplayName("A page after the last one is empty, keeps the total and reads no versions")
        void pageWithoutFacts_isEmptyWithoutReadingVersions() {
            // Arrange: the organization has three facts, and none of them is on the fifth page.
            aPageOfFacts(PageRequest.of(4, 25), List.of(), 3);

            // Act: a member opens the fifth page.
            Page<FactListResponse> factList = service.list(organizationId, user, request);

            // Assert: the page is empty, the total still counts the three facts, and no versions were read.
            assertThat(factList.getContent()).isEmpty();
            assertThat(factList.getTotalElements()).isEqualTo(3);
            verifyNoInteractions(factVersionRepository);
        }

        @Test
        @DisplayName("The filters of the request count from the current day in UTC")
        void filters_countFromTheUtcDayOfTheClock() {
            // Arrange: the clock is half an hour before midnight in UTC.
            aPageOfFacts(PageRequest.of(0, 25), List.of(), 0);

            try (MockedStatic<FactSpecification> specification = mockStatic(FactSpecification.class)) {
                // Act: a member lists the facts.
                service.list(organizationId, user, request);

                // Assert: the list is filtered for the organization, by the request and on that day.
                specification.verify(() -> FactSpecification.filterBy(organizationId, request,
                        LocalDate.of(2026, 11, 4)));
            }
        }

        @Test
        @DisplayName("An agent is refused before any fact or version is read")
        void agentCaller_isRefusedBeforeAnythingIsRead() {
            // Arrange: the caller is an agent, which may not list facts.
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refusal).when(agentValidator).ensureCallerIsNotAgent(user, AgentConstant.ACTION_FACT_LIST);
            // Act and assert: the agent gets the refusal, and nothing was read or mapped.
            assertThatThrownBy(() -> service.list(organizationId, user, request)).isSameAs(refusal);
            verifyNoInteractions(factRepository, factVersionRepository, factMapper);
        }
    }
}
