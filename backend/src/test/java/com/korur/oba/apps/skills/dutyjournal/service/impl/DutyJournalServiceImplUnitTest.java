package com.korur.oba.apps.skills.dutyjournal.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.dutyjournal.dto.internal.DutyJournalTextsInternal;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.skills.dutyjournal.repository.DutyJournalEntryRepository;
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;
import com.korur.oba.apps.skills.dutyjournal.validator.DutyJournalValidator;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Proves that an entry is stored for the duty of the locked run with its texts unchanged, that every refusal stores
 * nothing, and that the entries are counted only while the duty is locked.
 *
 * Bigger picture:
 * The rules on the texts and on the number of entries have their own tests; this one covers how the service joins them.
 * That two adds at the same moment really wait for each other can only be proven against PostgreSQL.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing the journal of a duty")
class DutyJournalServiceImplUnitTest {

    // Spaces and a line break around the text show that nothing is trimmed.
    private static final String OBSERVATION_WITH_SPACES = "  " + DutyJournalFixture.OBSERVATION + " \n";

    private final UUID runId = UUID.randomUUID();
    private final User agent = User.builder().id(UUID.randomUUID()).build();
    private final DutyJournalTextsInternal texts = new DutyJournalTextsInternal(OBSERVATION_WITH_SPACES,
            DutyJournalFixture.ACTION, DutyJournalFixture.REASON);

    // The running duty run of the agent, as the lock returns it.
    private final AgentRun lockedRun = AgentRun.builder().id(runId).organizationId(UUID.randomUUID())
            .dutyId(UUID.randomUUID()).build();

    // The entry as the save returns it with its id.
    private final DutyJournalEntry storedEntry = DutyJournalEntry.builder().id(UUID.randomUUID())
            .organizationId(lockedRun.getOrganizationId()).dutyId(lockedRun.getDutyId()).runId(runId)
            .observation(OBSERVATION_WITH_SPACES).action(DutyJournalFixture.ACTION).reason(DutyJournalFixture.REASON)
            .build();

    @Mock
    private DutyJournalEntryRepository dutyJournalEntryRepository;
    @Mock
    private DutyJournalValidator dutyJournalValidator;
    @Mock
    private AgentRunQueryService agentRunQueryService;
    // Takes the log lines; the tests only check that no text is in them.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyJournalServiceImpl dutyJournalService;

    // The run can be locked, has 19 entries, and the new entry can be saved.
    private void aRunWithRoomForOneEntry() {
        when(agentRunQueryService.lockRunningDutyRun(agent, runId)).thenReturn(lockedRun);
        when(dutyJournalEntryRepository.countByRunId(runId)).thenReturn(19L);
        when(dutyJournalEntryRepository.saveAndFlush(any(DutyJournalEntry.class))).thenReturn(storedEntry);
    }

    @Nested
    @DisplayName("Adding an entry to the journal of the agent's duty")
    class AddEntry {

        @Test
        @DisplayName("The entry belongs to the organization, duty and run of the locked run and keeps its texts")
        void allowedEntry_isStoredForTheLockedRunWithUnchangedTexts() {
            // Arrange: the run may add an entry.
            aRunWithRoomForOneEntry();

            // Act: the agent adds the entry.
            DutyJournalEntry addedEntry = dutyJournalService.addEntry(agent, runId, texts);

            // Assert
            // The entry handed to the save names the organization, duty and run of the locked run.
            ArgumentCaptor<DutyJournalEntry> newEntry = ArgumentCaptor.forClass(DutyJournalEntry.class);
            verify(dutyJournalEntryRepository).saveAndFlush(newEntry.capture());
            assertThat(newEntry.getValue().getOrganizationId()).isEqualTo(lockedRun.getOrganizationId());
            assertThat(newEntry.getValue().getDutyId()).isEqualTo(lockedRun.getDutyId());
            assertThat(newEntry.getValue().getRunId()).isEqualTo(runId);
            // Its texts are the ones the agent wrote, with the spaces around them.
            assertThat(newEntry.getValue().getObservation()).isEqualTo(OBSERVATION_WITH_SPACES);
            assertThat(newEntry.getValue().getAction()).isEqualTo(DutyJournalFixture.ACTION);
            assertThat(newEntry.getValue().getReason()).isEqualTo(DutyJournalFixture.REASON);
            // The caller gets the entry as it was stored, with its id.
            assertThat(addedEntry).isSameAs(storedEntry);
        }

        @Test
        @DisplayName("The duty is locked before the entries are counted, and they are counted before the save")
        void allowedEntry_isCountedOnlyAfterTheLock() {
            // Arrange: the run may add an entry.
            aRunWithRoomForOneEntry();

            // Act: the agent adds the entry.
            dutyJournalService.addEntry(agent, runId, texts);

            // Assert: first the lock, then the count, then the save.
            InOrder order = inOrder(agentRunQueryService, dutyJournalEntryRepository);
            order.verify(agentRunQueryService).lockRunningDutyRun(agent, runId);
            order.verify(dutyJournalEntryRepository).countByRunId(runId);
            order.verify(dutyJournalEntryRepository).saveAndFlush(any(DutyJournalEntry.class));
        }

        @Test
        @DisplayName("A refused text locks nothing and stores nothing")
        void refusedText_locksAndStoresNothing() {
            // Arrange: one of the texts can not be stored.
            doThrow(new ValidationException(ExceptionDomainSkillsError.VAL_DUTY_JOURNAL_ACTION_INVALID))
                    .when(dutyJournalValidator).ensureTextsStorable(runId, texts);

            // Act and Assert: the agent gets the refusal of the text.
            assertThatThrownBy(() -> dutyJournalService.addEntry(agent, runId, texts))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_DTY_006"));

            // Assert: neither the run nor the journal was touched.
            verifyNoInteractions(agentRunQueryService, dutyJournalEntryRepository);
        }

        @Test
        @DisplayName("A run that may not write for its duty stores nothing")
        void refusedRun_storesNothing() {
            // Arrange: the run has already ended.
            when(agentRunQueryService.lockRunningDutyRun(agent, runId))
                    .thenThrow(new ConflictException(ExceptionDomainSkillsError.AGW_RUN_NOT_RUNNING));

            // Act and Assert: the agent gets the refusal of the run.
            assertThatThrownBy(() -> dutyJournalService.addEntry(agent, runId, texts))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_019"));

            // Assert: the journal was not touched.
            verifyNoInteractions(dutyJournalEntryRepository);
        }

        @Test
        @DisplayName("A run that already added 20 entries stores no other one")
        void fullRun_storesNothing() {
            // Arrange
            // The run can be locked and has 20 entries.
            when(agentRunQueryService.lockRunningDutyRun(agent, runId)).thenReturn(lockedRun);
            when(dutyJournalEntryRepository.countByRunId(runId)).thenReturn(20L);
            // A run with 20 entries has no room.
            doThrow(new ConflictException(ExceptionDomainSkillsError.STA_DUTY_JOURNAL_RUN_FULL))
                    .when(dutyJournalValidator).ensureRunHasRoomForEntry(runId, 20L);

            // Act and Assert: the agent learns that its run is full.
            assertThatThrownBy(() -> dutyJournalService.addEntry(agent, runId, texts))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_DTY_008"));

            // Assert: nothing was saved.
            verify(dutyJournalEntryRepository, never()).saveAndFlush(any(DutyJournalEntry.class));
        }

        @Test
        @DisplayName("The texts of a stored entry never reach a log line")
        void storedEntry_staysOutOfTheLogs() {
            // Arrange: the run may add an entry.
            aRunWithRoomForOneEntry();

            // Act: the agent adds the entry.
            dutyJournalService.addEntry(agent, runId, texts);

            // Assert: nothing handed to the log holds one of the three texts.
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(DutyJournalFixture.OBSERVATION,
                            DutyJournalFixture.ACTION, DutyJournalFixture.REASON);
                }
            }
        }
    }
}
