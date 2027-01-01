package com.korur.oba.apps.kaya.dutyaction.service.impl;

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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionVerdictRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves that the verdict on a proposed action is answered as it is stored, and that an action without a verdict gets
 * an empty answer.
 *
 * Bigger picture:
 * Which verdict belongs to an organization is decided by the query, which has its own test against the database.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the verdicts on proposed duty actions")
class DutyActionVerdictQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID proposalId = UUID.randomUUID();

    @Mock
    private DutyActionVerdictRepository dutyActionVerdictRepository;
    // Takes the start and end logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyActionVerdictQueryServiceImpl dutyActionVerdictQueryService;

    @Nested
    @DisplayName("Finding the verdict on a proposed action")
    class FindVerdict {

        @Test
        @DisplayName("The verdict on an action of the organization is answered as it is stored")
        void judgedAction_givesItsVerdict() {
            // Arrange: the organization has a verdict on the action.
            DutyActionVerdict storedVerdict = DutyActionVerdict.builder().organizationId(organizationId)
                    .proposalId(proposalId).build();
            when(dutyActionVerdictRepository.findByProposalIdAndOrganizationId(proposalId, organizationId))
                    .thenReturn(Optional.of(storedVerdict));

            // Act: the verdict is looked for.
            Optional<DutyActionVerdict> foundVerdict = dutyActionVerdictQueryService.findVerdict(organizationId,
                    proposalId);

            // Assert: it is that verdict.
            assertThat(foundVerdict).containsSame(storedVerdict);
        }

        @Test
        @DisplayName("An action without a verdict gets an empty answer, not an exception")
        void actionWithoutAVerdict_givesAnEmptyAnswer() {
            // Arrange: the organization has no verdict on the action.
            when(dutyActionVerdictRepository.findByProposalIdAndOrganizationId(proposalId, organizationId))
                    .thenReturn(Optional.empty());

            // Act: the verdict is looked for.
            Optional<DutyActionVerdict> foundVerdict = dutyActionVerdictQueryService.findVerdict(organizationId,
                    proposalId);

            // Assert: there is none.
            assertThat(foundVerdict).isEmpty();
        }
    }
}
