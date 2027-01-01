package com.korur.oba.apps.kaya.dutyaction.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Limit;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.dutyaction.dto.projection.UnapprovedDutyActionProjection;
import com.korur.oba.apps.kaya.dutyaction.dto.response.DutyActionReviewResponse;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.mapper.DutyActionProposalMapper;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository;
import com.korur.oba.apps.kaya.dutyaction.validator.DutyActionVerdictValidator;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;

/**
 * Purpose:
 * Proves that only the reviewer agent reaches a proposed action, that the action is looked up within the organization of
 * that agent, and that only a found action is shaped into an answer. Also proves which unapproved actions of a duty are
 * asked for.
 *
 * Bigger picture:
 * The checks and the shape of the answer have their own tests; this one covers how the service joins them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading a proposed duty action")
class DutyActionProposalQueryServiceImplUnitTest {

    // Finer than the microseconds that the database keeps.
    private static final Instant NOW = Instant.parse("2026-10-20T20:15:30.123456789Z");

    private final UUID proposalId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();
    private final User reviewer = User.builder().id(UUID.randomUUID())
            .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();

    @Mock
    private DutyActionProposalRepository dutyActionProposalRepository;
    @Mock
    private DutyActionProposalMapper dutyActionProposalMapper;
    @Mock
    private DutyActionVerdictValidator dutyActionVerdictValidator;
    @Mock
    private AgentReviewValidator agentReviewValidator;
    // Takes the start and end logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    private DutyActionProposalQueryServiceImpl dutyActionProposalQueryService;

    @BeforeEach
    void setUp() {
        dutyActionProposalQueryService = new DutyActionProposalQueryServiceImpl(dutyActionProposalRepository,
                dutyActionProposalMapper, dutyActionVerdictValidator, agentReviewValidator,
                Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    @Nested
    @DisplayName("Reading a proposed action for review")
    class GetProposalForReview {

        @Test
        @DisplayName("The reviewer agent gets the action of its organization as the mapper describes it")
        void actionOfTheOrganization_isAnswered() {
            // Arrange
            // The organization of the reviewer has the action.
            DutyActionProposal proposal = DutyActionProposal.builder().id(proposalId)
                    .organizationId(organizationId).build();
            Optional<DutyActionProposal> foundProposal = Optional.of(proposal);
            when(dutyActionProposalRepository.findByIdAndOrganizationId(proposalId, organizationId))
                    .thenReturn(foundProposal);
            when(dutyActionVerdictValidator.ensureProposalFound(foundProposal, proposalId)).thenReturn(proposal);
            // The mapper describes it.
            DutyActionReviewResponse describedProposal = DutyActionReviewResponse.builder()
                    .proposalId(proposalId).build();
            when(dutyActionProposalMapper.toReviewResponse(proposal)).thenReturn(describedProposal);

            // Act: the reviewer reads the action.
            DutyActionReviewResponse proposalForReview = dutyActionProposalQueryService
                    .getProposalForReview(reviewer, proposalId);

            // Assert: the reviewer gets that description.
            assertThat(proposalForReview).isSameAs(describedProposal);
        }

        @Test
        @DisplayName("Any caller but the reviewer agent is refused before anything is looked up")
        void refusedCaller_leadsToNoLookup() {
            // Arrange: the caller is not the reviewer agent.
            ForbiddenException refusal = new ForbiddenException(
                    ExceptionDomainKayaError.AGW_REVIEW_NOT_REVIEWER_AGENT);
            doThrow(refusal).when(agentReviewValidator).ensureReviewerAgent(reviewer);

            // Act and Assert: the caller gets the refusal.
            assertThatThrownBy(() -> dutyActionProposalQueryService.getProposalForReview(reviewer, proposalId))
                    .isSameAs(refusal);
            // Nothing was looked up or mapped.
            verifyNoInteractions(dutyActionProposalRepository, dutyActionVerdictValidator, dutyActionProposalMapper);
        }

        @Test
        @DisplayName("An action that the organization of the reviewer does not have is refused and never mapped")
        void actionNotFound_isNeverMapped() {
            // Arrange: the organization of the reviewer has no such action.
            Optional<DutyActionProposal> nothingFound = Optional.empty();
            when(dutyActionProposalRepository.findByIdAndOrganizationId(proposalId, organizationId))
                    .thenReturn(nothingFound);
            NotFoundException refusal = new NotFoundException(ExceptionDomainKayaError.NOT_DUTY_ACTION_PROPOSAL_FOUND);
            when(dutyActionVerdictValidator.ensureProposalFound(nothingFound, proposalId)).thenThrow(refusal);

            // Act and Assert: the refusal reaches the reviewer unchanged.
            assertThatThrownBy(() -> dutyActionProposalQueryService.getProposalForReview(reviewer, proposalId))
                    .isSameAs(refusal);
            // Nothing was mapped, so no duty was read either.
            verifyNoInteractions(dutyActionProposalMapper);
        }
    }

    @Nested
    @DisplayName("Finding the unapproved actions of a duty")
    class FindLatestUnapprovedActions {

        @Test
        @DisplayName("The newest 20 refused and expired actions are read, expired by the rule that closes a verdict")
        void unapprovedActions_areReadUpToTheEndOfTheVerdictWindow() {
            // Arrange
            // Twelve hours before now, without the part of a microsecond.
            Instant expiredUntil = Instant.parse("2026-10-20T08:15:30.123456Z");
            // The duty has one unapproved action.
            UUID dutyId = UUID.randomUUID();
            List<UnapprovedDutyActionProjection> storedActions = List.of(mock(UnapprovedDutyActionProjection.class));
            when(dutyActionProposalRepository.findLatestUnapprovedActions(organizationId, dutyId,
                    DutyActionDecision.REFUSED, expiredUntil, Limit.of(20))).thenReturn(storedActions);
            // One proposal was made exactly at that time, and one a microsecond later.
            DutyActionProposal proposalAtTheLimit = DutyActionProposal.builder().createdAt(expiredUntil).build();
            DutyActionProposal laterProposal = DutyActionProposal.builder()
                    .createdAt(expiredUntil.plus(1, ChronoUnit.MICROS)).build();

            // Act: the unapproved actions of the duty are read.
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalQueryService
                    .findLatestUnapprovedActions(organizationId, dutyId);

            // Assert: the stored actions come back as they are.
            assertThat(unapprovedActions).isSameAs(storedActions);
            // The time for a verdict is over for the first proposal and not for the second.
            assertThat(proposalAtTheLimit.isVerdictWindowOver(NOW)).isTrue();
            assertThat(laterProposal.isVerdictWindowOver(NOW)).isFalse();
        }
    }
}
