package com.korur.oba.apps.otak.fact.service.impl;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.exception.ExceptionDomainOtakError;
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.apps.otak.fact.mapper.FactMapper;
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.apps.otak.fact.validator.FactValidator;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Tests how a proposed version of a fact is numbered and stored, how a decision approves or retires one, and that a
 * refused proposal or decision changes nothing.
 *
 * Bigger picture:
 * The order of the steps keeps the numbers of a fact free of gaps and doubles when proposals arrive together, and keeps
 * a fact from having two approved versions.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@ExtendWith(MockitoExtension.class)
class FactServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();
    private final FactCreateRequest request = new FactCreateRequest("SAMPLE-KEY", "Sample text", "Sample source",
            LocalDate.of(2027, 12, 31), FactVisibility.INTERNAL, UUID.randomUUID());
    // The moment every decision is taken, and an approval that somebody else gave before it.
    private final Instant now = Instant.parse("2026-12-27T10:15:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final UUID earlierApproverId = UUID.randomUUID();
    private final Instant earlierApprovalMoment = Instant.parse("2026-11-02T09:00:00Z");
    private final Fact lockedFact = Fact.builder().id(UUID.randomUUID()).build();

    @Mock private FactRepository factRepository;
    @Mock private FactVersionRepository factVersionRepository;
    @Mock private FactMapper factMapper;
    @Mock private FactValidator factValidator;
    @Mock private AgentValidator agentValidator;
    @Mock private LoggingService loggingService;

    private FactServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new FactServiceImpl(factRepository, factVersionRepository, factMapper, factValidator,
                agentValidator, clock, loggingService);
    }

    // The key has a fact with this many versions, which the service gets locked.
    private Fact aLockedFactWithVersions(int latestVersionNumber) {
        Fact fact = Fact.builder().id(UUID.randomUUID()).latestVersionNumber(latestVersionNumber).build();
        when(factValidator.ensureFactForUpdate(organizationId, "SAMPLE-KEY")).thenReturn(fact);
        return fact;
    }

    // The service gets the fact of this version locked, and then the version itself.
    private void theFactIsLockedFor(FactVersion version) {
        when(factValidator.ensureFactOfVersionForUpdate(organizationId, version.getId())).thenReturn(lockedFact);
        when(factValidator.ensureVersionExists(organizationId, version.getId())).thenReturn(version);
    }

    // A version in this status without any decision on record, whose fact the service gets locked.
    private FactVersion aLockedVersion(FactStatus status) {
        FactVersion version = FactVersion.builder().id(UUID.randomUUID()).fact(lockedFact).status(status).build();
        theFactIsLockedFor(version);
        return version;
    }

    // A version that somebody else approved earlier.
    private FactVersion anApprovedVersion() {
        return FactVersion.builder().id(UUID.randomUUID()).fact(lockedFact).status(FactStatus.APPROVED)
                .approvedByUserId(earlierApproverId).approvedAt(earlierApprovalMoment).build();
    }

    // The database stores the version, and the caller gets it back as this answer.
    private FactVersionResponse anAnswerForTheStored(FactVersion version) {
        FactVersionResponse storedAnswer = FactVersionResponse.builder().id(version.getId()).build();
        when(factVersionRepository.saveAndFlush(version)).thenReturn(version);
        when(factMapper.toVersionResponse(version)).thenReturn(storedAnswer);
        return storedAnswer;
    }

    // The caller is an agent, which may not decide on a fact.
    private ForbiddenException anAgentRefusal() {
        ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
        doThrow(refusal).when(agentValidator).ensureCallerIsNotAgent(user, AgentConstant.ACTION_FACT_DECIDE);
        return refusal;
    }

    @Nested
    @DisplayName("Proposing a version of a fact")
    class Propose {

        @ParameterizedTest(name = "after {0} versions the next is {1}")
        @CsvSource({"0, 1", "3, 4"})
        @DisplayName("A proposal takes the next number of its fact and names the caller as proposer")
        void acceptedProposal_isStoredWithTheNextNumber(int latestNumber, int nextNumber) {
            // Arrange: the fact is locked, and the database answers with the stored version.
            Fact fact = aLockedFactWithVersions(latestNumber);
            FactVersion version = new FactVersion();
            FactVersion storedVersion = FactVersion.builder().id(UUID.randomUUID()).build();
            FactVersionResponse storedAnswer = FactVersionResponse.builder().id(storedVersion.getId()).build();
            when(factMapper.toEntity(organizationId, request)).thenReturn(version);
            when(factVersionRepository.saveAndFlush(version)).thenReturn(storedVersion);
            when(factMapper.toVersionResponse(storedVersion)).thenReturn(storedAnswer);

            // Act: the caller proposes the version.
            FactVersionResponse answer = service.propose(organizationId, user, request);

            // Assert: the version belongs to the fact, waits for a decision and has the next number.
            assertThat(answer).isSameAs(storedAnswer);
            assertThat(version.getFact()).isSameAs(fact);
            assertThat(version.getVersionNumber()).isEqualTo(nextNumber);
            assertThat(fact.getLatestVersionNumber()).isEqualTo(nextNumber);
            assertThat(version.getStatus()).isEqualTo(FactStatus.PROPOSED);
            assertThat(version.getProposedByUserId()).isEqualTo(user.getId());
            // The request is checked first; then the fact is created, locked and checked before the version is saved.
            InOrder steps = inOrder(factValidator, factRepository, factVersionRepository);
            steps.verify(factValidator).ensureOwnerIsActivePersonWithAccess(organizationId, request.ownerUserId());
            steps.verify(factValidator).ensureEndDateNotPast(request.endDate());
            steps.verify(factRepository).insertIfAbsent(organizationId, "SAMPLE-KEY");
            steps.verify(factValidator).ensureFactForUpdate(organizationId, "SAMPLE-KEY");
            steps.verify(factValidator).ensureNoOpenProposal(organizationId, fact.getId());
            steps.verify(factVersionRepository).saveAndFlush(version);
        }

        @Test
        @DisplayName("A refused owner stops the proposal before anything is read or written")
        void refusedOwner_touchesNoRepository() {
            // Arrange: the owner may not own a fact.
            ValidationException refusal =
                    new ValidationException(ExceptionDomainOtakError.VAL_FACT_OWNER_NOT_ACTIVE_PERSON);
            doThrow(refusal).when(factValidator)
                    .ensureOwnerIsActivePersonWithAccess(organizationId, request.ownerUserId());
            // Act and assert: the caller gets the refusal, and no fact or version is touched.
            assertThatThrownBy(() -> service.propose(organizationId, user, request)).isSameAs(refusal);
            verifyNoInteractions(factRepository, factVersionRepository);
        }

        @Test
        @DisplayName("A refused end date stops the proposal before anything is read or written")
        void refusedEndDate_touchesNoRepository() {
            // Arrange: the end date is past.
            ValidationException refusal = new ValidationException(ExceptionDomainOtakError.VAL_FACT_END_DATE_PAST);
            doThrow(refusal).when(factValidator).ensureEndDateNotPast(request.endDate());
            // Act and assert: the caller gets the refusal, and no fact or version is touched.
            assertThatThrownBy(() -> service.propose(organizationId, user, request)).isSameAs(refusal);
            verifyNoInteractions(factRepository, factVersionRepository);
        }

        @Test
        @DisplayName("While a proposal is open, another one is not saved and uses up no number")
        void openProposal_savesNothingAndKeepsTheCounter() {
            // Arrange: the fact has three versions, and the last one waits for a decision.
            Fact fact = aLockedFactWithVersions(3);
            ConflictException refusal = new ConflictException(ExceptionDomainOtakError.STA_FACT_PROPOSAL_OPEN);
            doThrow(refusal).when(factValidator).ensureNoOpenProposal(organizationId, fact.getId());
            // Act and assert: the caller gets the refusal, nothing is saved and the counter stands.
            assertThatThrownBy(() -> service.propose(organizationId, user, request)).isSameAs(refusal);
            verifyNoInteractions(factVersionRepository);
            assertThat(fact.getLatestVersionNumber()).isEqualTo(3);
        }
    }

    @Nested
    @DisplayName("Approving a proposed version")
    class Approve {

        @Test
        @DisplayName("An approval retires the approved version before it, at the same moment and by the same person")
        void approvalOfANewVersion_retiresTheEarlierOneFirst() {
            // Arrange: the fact has an approved version, and a newer one waits for a decision.
            FactVersion proposedVersion = aLockedVersion(FactStatus.PROPOSED);
            FactVersion earlierVersion = anApprovedVersion();
            when(factVersionRepository.findByFactIdAndOrganizationIdAndStatus(
                    lockedFact.getId(), organizationId, FactStatus.APPROVED)).thenReturn(Optional.of(earlierVersion));
            // A flush writes every changed version, so the new one is still proposed when the earlier one is saved.
            when(factVersionRepository.saveAndFlush(earlierVersion)).thenAnswer(invocation -> {
                assertThat(earlierVersion.getStatus()).isEqualTo(FactStatus.RETIRED);
                assertThat(proposedVersion.getStatus()).isEqualTo(FactStatus.PROPOSED);
                return earlierVersion;
            });
            FactVersionResponse storedAnswer = anAnswerForTheStored(proposedVersion);
            // The clock moves on with every reading, so only one reading gives both versions the same moment.
            Clock movingClock = mock(Clock.class);
            when(movingClock.instant()).thenReturn(now, now.plusSeconds(1));
            service = new FactServiceImpl(factRepository, factVersionRepository, factMapper, factValidator,
                    agentValidator, movingClock, loggingService);

            // Act: the person approves the newer version.
            FactVersionResponse answer = service.approve(organizationId, user, proposedVersion.getId());

            // Assert: the newer version is approved, by this person and at this moment.
            assertThat(answer).isSameAs(storedAnswer);
            assertThat(proposedVersion.getStatus()).isEqualTo(FactStatus.APPROVED);
            assertThat(proposedVersion.getApprovedByUserId()).isEqualTo(user.getId());
            assertThat(proposedVersion.getApprovedAt()).isEqualTo(now);
            // The earlier version is retired by the same person at the same moment, and keeps its own approval.
            assertThat(earlierVersion.getRetiredByUserId()).isEqualTo(user.getId());
            assertThat(earlierVersion.getRetiredAt()).isEqualTo(proposedVersion.getApprovedAt());
            assertThat(earlierVersion.getApprovedByUserId()).isEqualTo(earlierApproverId);
            assertThat(earlierVersion.getApprovedAt()).isEqualTo(earlierApprovalMoment);
            // The caller is checked first; then the fact is locked, and its version loaded and checked before a save.
            InOrder steps = inOrder(agentValidator, factValidator, factVersionRepository);
            steps.verify(agentValidator).ensureCallerIsNotAgent(user, AgentConstant.ACTION_FACT_DECIDE);
            steps.verify(factValidator).ensureFactOfVersionForUpdate(organizationId, proposedVersion.getId());
            steps.verify(factValidator).ensureVersionExists(organizationId, proposedVersion.getId());
            steps.verify(factValidator).ensureProposed(proposedVersion);
            steps.verify(factVersionRepository).saveAndFlush(earlierVersion);
            steps.verify(factVersionRepository).saveAndFlush(proposedVersion);
        }

        @Test
        @DisplayName("A first approval saves only the approved version")
        void firstApproval_savesOnce() {
            // Arrange: the fact has no approved version yet.
            FactVersion proposedVersion = aLockedVersion(FactStatus.PROPOSED);
            when(factVersionRepository.findByFactIdAndOrganizationIdAndStatus(
                    lockedFact.getId(), organizationId, FactStatus.APPROVED)).thenReturn(Optional.empty());
            FactVersionResponse storedAnswer = anAnswerForTheStored(proposedVersion);

            // Act: the person approves the version.
            FactVersionResponse answer = service.approve(organizationId, user, proposedVersion.getId());

            // Assert: the version is approved, and it is the only one saved.
            assertThat(answer).isSameAs(storedAnswer);
            assertThat(proposedVersion.getStatus()).isEqualTo(FactStatus.APPROVED);
            verify(factVersionRepository, times(1)).saveAndFlush(any());
        }

        @Test
        @DisplayName("An agent may not approve, and nothing is read or locked for it")
        void agent_isRefusedBeforeAnythingIsRead() {
            // Arrange: the caller is an agent.
            ForbiddenException refusal = anAgentRefusal();
            // Act and assert: the agent gets the refusal, and no fact or version is touched.
            assertThatThrownBy(() -> service.approve(organizationId, user, UUID.randomUUID())).isSameAs(refusal);
            verifyNoInteractions(factValidator, factRepository, factVersionRepository);
        }

        @Test
        @DisplayName("A version that no longer waits for a decision is not approved, and nothing is saved")
        void versionNotProposed_savesNothing() {
            // Arrange: the version was retired before.
            FactVersion version = aLockedVersion(FactStatus.RETIRED);
            ConflictException refusal = new ConflictException(ExceptionDomainOtakError.STA_FACT_VERSION_NOT_PROPOSED);
            doThrow(refusal).when(factValidator).ensureProposed(version);
            // Act and assert: the caller gets the refusal, and no version is read or saved after it.
            assertThatThrownBy(() -> service.approve(organizationId, user, version.getId())).isSameAs(refusal);
            verifyNoInteractions(factVersionRepository);
            assertThat(version.getStatus()).isEqualTo(FactStatus.RETIRED);
        }
    }

    @Nested
    @DisplayName("Retiring a version")
    class Retire {

        @Test
        @DisplayName("Retiring an approved version records who did it and when, and keeps its approval")
        void approvedVersion_isRetiredAndKeepsItsApproval() {
            // Arrange: somebody else approved the version earlier.
            FactVersion version = anApprovedVersion();
            theFactIsLockedFor(version);
            FactVersionResponse storedAnswer = anAnswerForTheStored(version);

            // Act: the person retires the version.
            FactVersionResponse answer = service.retire(organizationId, user, version.getId());

            // Assert: the version is retired by this person at this moment, and its approval stands.
            assertThat(answer).isSameAs(storedAnswer);
            assertThat(version.getStatus()).isEqualTo(FactStatus.RETIRED);
            assertThat(version.getRetiredByUserId()).isEqualTo(user.getId());
            assertThat(version.getRetiredAt()).isEqualTo(now);
            assertThat(version.getApprovedByUserId()).isEqualTo(earlierApproverId);
            assertThat(version.getApprovedAt()).isEqualTo(earlierApprovalMoment);
            // The caller is checked first; then the fact is locked, and its version loaded and checked before a save.
            InOrder steps = inOrder(agentValidator, factValidator, factVersionRepository);
            steps.verify(agentValidator).ensureCallerIsNotAgent(user, AgentConstant.ACTION_FACT_DECIDE);
            steps.verify(factValidator).ensureFactOfVersionForUpdate(organizationId, version.getId());
            steps.verify(factValidator).ensureVersionExists(organizationId, version.getId());
            steps.verify(factValidator).ensureNotRetired(version);
            steps.verify(factVersionRepository).saveAndFlush(version);
        }

        @Test
        @DisplayName("Retiring a proposed version declines it without recording an approval")
        void proposedVersion_isDeclinedWithoutAnApproval() {
            // Arrange: the version waits for a decision.
            FactVersion version = aLockedVersion(FactStatus.PROPOSED);
            anAnswerForTheStored(version);

            // Act: the person declines the version.
            service.retire(organizationId, user, version.getId());

            // Assert: the version is retired by this person, and nobody counts as its approver.
            assertThat(version.getStatus()).isEqualTo(FactStatus.RETIRED);
            assertThat(version.getRetiredByUserId()).isEqualTo(user.getId());
            assertThat(version.getRetiredAt()).isEqualTo(now);
            assertThat(version.getApprovedByUserId()).isNull();
            assertThat(version.getApprovedAt()).isNull();
        }

        @Test
        @DisplayName("An agent may not retire, and nothing is read or locked for it")
        void agent_isRefusedBeforeAnythingIsRead() {
            // Arrange: the caller is an agent.
            ForbiddenException refusal = anAgentRefusal();
            // Act and assert: the agent gets the refusal, and no fact or version is touched.
            assertThatThrownBy(() -> service.retire(organizationId, user, UUID.randomUUID())).isSameAs(refusal);
            verifyNoInteractions(factValidator, factRepository, factVersionRepository);
        }

        @Test
        @DisplayName("A retired version is not retired again, and nothing is saved")
        void retiredVersion_savesNothing() {
            // Arrange: the version was retired before.
            FactVersion version = aLockedVersion(FactStatus.RETIRED);
            ConflictException refusal = new ConflictException(ExceptionDomainOtakError.STA_FACT_VERSION_RETIRED);
            doThrow(refusal).when(factValidator).ensureNotRetired(version);
            // Act and assert: the caller gets the refusal, nothing is saved and no new retirer is recorded.
            assertThatThrownBy(() -> service.retire(organizationId, user, version.getId())).isSameAs(refusal);
            verifyNoInteractions(factVersionRepository);
            assertThat(version.getRetiredByUserId()).isNull();
        }
    }
}
