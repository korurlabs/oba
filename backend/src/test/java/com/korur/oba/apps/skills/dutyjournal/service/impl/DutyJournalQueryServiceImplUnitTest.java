package com.korur.oba.apps.skills.dutyjournal.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.duty.validator.DutyValidator;
import com.korur.oba.apps.skills.dutyjournal.dto.request.DutyJournalEntryQueryRequest;
import com.korur.oba.apps.skills.dutyjournal.dto.response.DutyJournalEntryListResponse;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.skills.dutyjournal.mapper.DutyJournalEntryMapper;
import com.korur.oba.apps.skills.dutyjournal.repository.DutyJournalEntryRepository;
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;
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
 * Proves that {@link DutyJournalQueryServiceImpl} asks for the journal of the given duty in the given organization and
 * hands on the entries as they were found. For a person it proves that a page keeps the paging and the total of what is
 * stored, and that an agent or a duty the organization does not have is refused before an entry is read.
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
    private final User user = User.builder().id(UUID.randomUUID()).build();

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

    @Nested
    @DisplayName("Listing the journal of a duty for a person")
    class ListEntries {

        private final DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();

        @Test
        @DisplayName("A page holds the rows of the stored entries, with the paging and the total of the stored page")
        void storedPage_isShownWithItsPagingAndTotal() {
            // Arrange
            // The second page of two, out of five entries of the duty.
            Pageable pageable = PageRequest.of(1, 2);
            List<DutyJournalEntry> entries = List.of(anEntry("2026-12-01T10:00:00Z"), anEntry("2026-12-01T09:00:00Z"));
            when(sortResolver.toPageable(request)).thenReturn(pageable);
            when(dutyJournalEntryRepository.findByOrganizationIdAndDutyId(organizationId, dutyId, pageable))
                    .thenReturn(new PageImpl<>(entries, pageable, 5));
            // The mapper describes these entries.
            List<DutyJournalEntryListResponse> describedEntries = List.of(
                    DutyJournalEntryListResponse.builder().id(entries.getFirst().getId()).build(),
                    DutyJournalEntryListResponse.builder().id(entries.getLast().getId()).build());
            when(dutyJournalEntryMapper.toListResponses(entries)).thenReturn(describedEntries);

            // Act: the journal is listed.
            Page<DutyJournalEntryListResponse> page = dutyJournalQueryService.listEntries(user, organizationId, dutyId,
                    request);

            // Assert: the rows are those of the mapper, on the stored page.
            assertThat(page.getContent()).isEqualTo(describedEntries);
            assertThat(page.getTotalElements()).isEqualTo(5);
            assertThat(page.getPageable()).isEqualTo(pageable);
        }

        @Test
        @DisplayName("An agent is refused before the duty or any entry is looked up")
        void agentCaller_isRefusedBeforeAnyLookup() {
            // Arrange: the caller is an agent, which may not manage duties.
            ForbiddenException refusal = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refusal).when(agentValidator)
                    .ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);

            // Act and Assert: the agent gets the refusal.
            assertThatThrownBy(() -> dutyJournalQueryService.listEntries(user, organizationId, dutyId, request))
                    .isSameAs(refusal);
            // No duty was looked up, and nothing was paged, read or mapped.
            verifyNoInteractions(dutyValidator, sortResolver, dutyJournalEntryRepository, dutyJournalEntryMapper);
        }

        @Test
        @DisplayName("A duty the organization does not have is refused, and no journal is read")
        void dutyNotFound_isRefusedBeforeTheJournalIsRead() {
            // Arrange: the organization does not have the duty.
            NotFoundException refusal = new NotFoundException(ExceptionDomainSkillsError.NOT_DUTY_FOUND);
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenThrow(refusal);

            // Act and Assert: the refusal reaches the reader unchanged.
            assertThatThrownBy(() -> dutyJournalQueryService.listEntries(user, organizationId, dutyId, request))
                    .isSameAs(refusal);
            // No entry was read.
            verifyNoInteractions(dutyJournalEntryRepository);
        }
    }
}
