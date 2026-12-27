package com.korur.oba.apps.otak.fact.service.impl;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.LocalDate;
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
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Tests how a proposed version of a fact is numbered and stored, and that a refused one changes nothing.
 *
 * Bigger picture:
 * The order of the steps keeps the numbers of a fact free of gaps and doubles when proposals arrive together.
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

    @Mock private FactRepository factRepository;
    @Mock private FactVersionRepository factVersionRepository;
    @Mock private FactMapper factMapper;
    @Mock private FactValidator factValidator;
    @Mock private LoggingService loggingService;

    @InjectMocks private FactServiceImpl service;

    // The key has a fact with this many versions, which the service gets locked.
    private Fact aLockedFactWithVersions(int latestVersionNumber) {
        Fact fact = Fact.builder().id(UUID.randomUUID()).latestVersionNumber(latestVersionNumber).build();
        when(factValidator.ensureFactForUpdate(organizationId, "SAMPLE-KEY")).thenReturn(fact);
        return fact;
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
}
