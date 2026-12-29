package com.korur.oba.apps.kaya.dutyjournal.service.impl;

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
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.validator.DutyValidator;
import com.korur.oba.apps.kaya.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.kaya.dutyjournal.mapper.DutyJournalEntryMapper;
import com.korur.oba.apps.kaya.dutyjournal.repository.DutyJournalEntryRepository;
import com.korur.oba.apps.kaya.dutyjournal.support.DutyJournalFixture;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;

/**
 * Purpose:
 * Proves that {@link DutyJournalQueryServiceImpl} asks for the journal of the given duty in the given organization and
 * hands on the entries as they were found.
 *
 * Bigger picture:
 * The order, the bound and the filters belong to the query itself, so they are proven against PostgreSQL and not here.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
class DutyJournalQueryServiceImplUnitTest {

    @Mock
    private DutyJournalEntryRepository dutyJournalEntryRepository;
    @Mock
    private DutyJournalEntryMapper dutyJournalEntryMapper;
    @Mock
    private DutyValidator dutyValidator;
    @Mock
    private AgentValidator agentValidator;
    @Mock
    private SortResolver sortResolver;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyJournalQueryServiceImpl dutyJournalQueryService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();

    // An entry of the duty's journal that was written at the given time.
    private DutyJournalEntry anEntry(String writtenAt) {
        return DutyJournalEntry.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .dutyId(dutyId)
                .runId(UUID.randomUUID())
                .observation(DutyJournalFixture.OBSERVATION)
                .action(DutyJournalFixture.ACTION)
                .reason(DutyJournalFixture.REASON)
                .createdAt(Instant.parse(writtenAt))
                .build();
    }

    @Nested
    @DisplayName("Finding the latest entries of a duty's journal")
    class FindLatestEntries {

        @Test
        @DisplayName("The entries of the duty in the organization come back unchanged and in the order they were found")
        void entriesOfTheDuty_comeBackUnchangedInTheirOrder() {
            // Arrange: the journal of this duty in this organization has two entries, found newest first
            DutyJournalEntry newerEntry = anEntry("2026-12-01T10:00:00Z");
            DutyJournalEntry olderEntry = anEntry("2026-12-01T09:00:00Z");
            when(dutyJournalEntryRepository.findTop50ByOrganizationIdAndDutyIdOrderByCreatedAtDescIdDesc(
                    organizationId, dutyId)).thenReturn(List.of(newerEntry, olderEntry));

            // Act: the latest entries of the duty are read
            List<DutyJournalEntry> latestEntries = dutyJournalQueryService.findLatestEntries(organizationId, dutyId);

            // Assert: the same two entries come back, the newer one first
            assertThat(latestEntries).containsExactly(newerEntry, olderEntry);
        }
    }
}
