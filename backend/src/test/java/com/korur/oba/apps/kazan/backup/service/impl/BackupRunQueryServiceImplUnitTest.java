package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunListResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStartedBy;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapperImpl;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the reads of backup runs: the sort whitelist, the page, the list rows and the lookups compliance evidence uses.
 *
 * Bigger picture:
 * Only the offered fields reach the database sort, the default is newest start first, and every sort ends with id
 * descending so pages stay stable. Evidence cites runs through these reads, so a foreign run must read as absent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Backup run reads")
class BackupRunQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private BackupRunRepository runRepository;

    // Answers the locking lookup of the source row.
    @Mock
    private BackupSourceRepository sourceRepository;

    private BackupRunQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BackupRunQueryServiceImpl(runRepository, sourceRepository, new BackupRunMapperImpl(),
                new SortResolver(new LoggingService()), new LoggingService());
    }

    @SuppressWarnings("unchecked")
    private Pageable pageableOf(BackupRunQueryRequest query) {
        when(runRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        service.listRuns(organizationId, query);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(runRepository).findAll(any(Specification.class), pageable.capture());
        return pageable.getValue();
    }

    private Sort sortOf(BackupRunQueryRequest query) {
        return pageableOf(query).getSort();
    }

    private static BackupRunQueryRequest query(String sortBy, String sortDirection) {
        BackupRunQueryRequest query = new BackupRunQueryRequest();
        query.setSortBy(sortBy);
        query.setSortDirection(sortDirection);
        return query;
    }

    @Nested
    @DisplayName("Listing runs")
    class ListRuns {

        @Test
        @DisplayName("Without a sort the runs are ordered by start then id, newest first")
        void noSort_ordersByStartedAtThenIdDescending() {
            // Act
            Sort sort = sortOf(query(null, null));

            // Assert
            assertThat(sort.toString()).isEqualTo("startedAt: DESC,id: DESC");
        }

        @ParameterizedTest
        @ValueSource(strings = {"organizationId", "sourceId", "id", "createdAt", "completedAt", "kind", "unknown", ""})
        @NullSource
        @DisplayName("A field that is not offered falls back to the default sort")
        void fieldNotOffered_fallsBackToTheDefaultSort(String sortBy) {
            // Act
            Sort sort = sortOf(query(sortBy, "asc"));

            // Assert
            assertThat(sort.toString()).isEqualTo("startedAt: DESC,id: DESC");
        }

        @ParameterizedTest
        @CsvSource({"startedAt, asc, 'startedAt: ASC,id: DESC'", "finishedAt, desc, 'finishedAt: DESC,id: DESC'",
                "startedBy, asc, 'startedBy: ASC,id: DESC'", "status, desc, 'status: DESC,id: DESC'",
                "externalName, DESC, 'externalName: DESC,id: DESC'", "syncedAt, desc, 'syncedAt: DESC,id: DESC'"})
        @DisplayName("An offered field sorts by it, then id descending")
        void offeredField_sortsByItThenIdDescending(String sortBy, String direction, String expected) {
            // Act
            Sort sort = sortOf(query(sortBy, direction));

            // Assert
            assertThat(sort.toString()).isEqualTo(expected);
        }

        @Test
        @DisplayName("A sort field without a direction is ascending")
        void sortByWithoutDirection_isAscending() {
            // Act
            Sort sort = sortOf(query("startedBy", null));

            // Assert
            assertThat(sort.toString()).isEqualTo("startedBy: ASC,id: DESC");
        }

        @Test
        @DisplayName("A one-based page and an amount become a zero-based page")
        void pageAndAmount_becomeAZeroBasedPage() {
            // Arrange
            BackupRunQueryRequest query = query(null, null);
            query.setPage(3);
            query.setAmount(10);

            // Act
            Pageable pageable = pageableOf(query);

            // Assert
            assertThat(pageable.getPageNumber()).isEqualTo(2);
            assertThat(pageable.getPageSize()).isEqualTo(10);
        }

        @Test
        @DisplayName("Each run becomes a list row with its status, starter and moments")
        @SuppressWarnings("unchecked")
        void runs_becomeListRows() {
            // Arrange
            Instant startedAt = Instant.parse("2026-12-05T04:00:00Z");
            BackupRun run = BackupRun.builder().organizationId(organizationId).externalName("job-1")
                    .startedAt(startedAt).finishedAt(startedAt.plusSeconds(60)).durationSeconds(60L)
                    .startedBy(BackupRunStartedBy.MANUAL).status(BackupRunStatus.COMPLETED).build();
            when(runRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(run)));

            // Act
            Page<BackupRunListResponse> page = service.listRuns(organizationId, query(null, null));

            // Assert
            assertThat(page.getContent()).singleElement().satisfies(row -> {
                assertThat(row.externalName()).isEqualTo("job-1");
                assertThat(row.startedBy()).isEqualTo(BackupRunStartedBy.MANUAL);
                assertThat(row.status()).isEqualTo(BackupRunStatus.COMPLETED);
                assertThat(row.durationSeconds()).isEqualTo(60L);
            });
        }
    }

    @Nested
    @DisplayName("Finding a run")
    class FindRun {

        @Test
        @DisplayName("A run of the organization is returned as the repository found it")
        void runOfTheOrganization_isReturned() {
            // Arrange
            UUID runId = UUID.randomUUID();
            BackupRun run = BackupRun.builder().id(runId).organizationId(organizationId).build();
            when(runRepository.findByIdAndOrganizationId(runId, organizationId)).thenReturn(Optional.of(run));

            // Act
            Optional<BackupRun> found = service.findRun(organizationId, runId);

            // Assert
            assertThat(found).containsSame(run);
        }

        @Test
        @DisplayName("A run of another organization reads as empty")
        void runOfAnotherOrganization_isEmpty() {
            // Arrange
            UUID runId = UUID.randomUUID();
            when(runRepository.findByIdAndOrganizationId(runId, organizationId)).thenReturn(Optional.empty());

            // Act
            Optional<BackupRun> found = service.findRun(organizationId, runId);

            // Assert
            assertThat(found).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding runs by id")
    class FindRunsByIds {

        @Test
        @DisplayName("The runs of the organization with the given ids are returned")
        void ids_returnTheRunsOfTheOrganization() {
            // Arrange
            UUID runId = UUID.randomUUID();
            BackupRun run = BackupRun.builder().id(runId).build();
            when(runRepository.findByOrganizationIdAndIdIn(organizationId, Set.of(runId))).thenReturn(List.of(run));

            // Act
            List<BackupRun> runs = service.findRunsByIds(organizationId, Set.of(runId));

            // Assert
            assertThat(runs).containsExactly(run);
        }

        @Test
        @DisplayName("No ids read nothing, because an empty IN list is not valid everywhere")
        void noIds_readNothing() {
            // Act
            List<BackupRun> runs = service.findRunsByIds(organizationId, Set.of());

            // Assert
            assertThat(runs).isEmpty();
            verify(runRepository, never()).findByOrganizationIdAndIdIn(any(), any());
        }
    }

    @Nested
    @DisplayName("Locking a live source")
    class LockLiveSource {

        @Test
        @DisplayName("A live source of the organization is locked through its row and answers true")
        void liveSourceOfTheOrganization_locksItsRowAndAnswersTrue() {
            // Arrange
            UUID sourceId = UUID.randomUUID();
            when(sourceRepository.findByIdAndOrganizationIdForUpdate(sourceId, organizationId))
                    .thenReturn(Optional.of(BackupSource.builder().id(sourceId).build()));

            // Act
            boolean locked = service.lockLiveSource(organizationId, sourceId);

            // Assert
            assertThat(locked).isTrue();
        }

        @Test
        @DisplayName("A deleted or foreign source answers false")
        void deletedOrForeignSource_answersFalse() {
            // Arrange
            UUID sourceId = UUID.randomUUID();
            when(sourceRepository.findByIdAndOrganizationIdForUpdate(sourceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act
            boolean locked = service.lockLiveSource(organizationId, sourceId);

            // Assert
            assertThat(locked).isFalse();
        }
    }
}
