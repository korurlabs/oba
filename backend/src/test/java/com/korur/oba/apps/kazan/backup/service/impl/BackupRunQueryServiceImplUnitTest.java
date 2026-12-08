package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapperImpl;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The sort whitelist of the backup run query service: only the offered fields reach the database sort, the
 * default is newest first, and every sort ends with id descending so pages stay stable.
 */
@ExtendWith(MockitoExtension.class)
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
        service = new BackupRunQueryServiceImpl(runRepository, sourceRepository, new BackupRunMapperImpl(), new SortResolver(new LoggingService()));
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

    @Test
    void listRuns_noSort_ordersByCompletedAtThenIdDescending() {
        assertThat(sortOf(query(null, null)).toString()).isEqualTo("completedAt: DESC,id: DESC");
    }

    @ParameterizedTest
    @ValueSource(strings = {"organizationId", "sourceId", "id", "createdAt", "unknown", ""})
    @NullSource
    void listRuns_fieldNotOffered_fallsBackToTheDefaultSort(String sortBy) {
        assertThat(sortOf(query(sortBy, "asc")).toString()).isEqualTo("completedAt: DESC,id: DESC");
    }

    @ParameterizedTest
    @CsvSource({"completedAt, asc, 'completedAt: ASC,id: DESC'", "completedAt, desc, 'completedAt: DESC,id: DESC'",
            "kind, asc, 'kind: ASC,id: DESC'", "externalName, DESC, 'externalName: DESC,id: DESC'",
            "syncedAt, desc, 'syncedAt: DESC,id: DESC'"})
    void listRuns_offeredField_sortsByItThenIdDescending(String sortBy, String direction, String expected) {
        assertThat(sortOf(query(sortBy, direction)).toString()).isEqualTo(expected);
    }

    @Test
    void listRuns_sortByWithoutDirection_isAscending() {
        assertThat(sortOf(query("kind", null)).toString()).isEqualTo("kind: ASC,id: DESC");
    }

    @Test
    void listRuns_pageAndAmount_becomeAZeroBasedPage() {
        BackupRunQueryRequest query = query(null, null);
        query.setPage(3);
        query.setAmount(10);

        Pageable pageable = pageableOf(query);

        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(10);
    }

    /**
     * Purpose:
     * Proves that a run of the organization is returned as the repository found it.
     *
     * Bigger picture:
     * Compliance evidence cites runs through this read, so it must hand back the stored run unchanged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void findRun_runOfTheOrganization_isReturned() {
        UUID runId = UUID.randomUUID();
        BackupRun run = BackupRun.builder().id(runId).organizationId(organizationId).build();
        when(runRepository.findByIdAndOrganizationId(runId, organizationId)).thenReturn(Optional.of(run));

        assertThat(service.findRun(organizationId, runId)).containsSame(run);
    }

    /**
     * Purpose:
     * Proves that a run the organization lookup does not find reads as empty.
     *
     * Bigger picture:
     * Evidence must never cite a run of another organization, so a foreign run is absent rather than an error that
     * reveals it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void findRun_runOfAnotherOrganization_isEmpty() {
        UUID runId = UUID.randomUUID();
        when(runRepository.findByIdAndOrganizationId(runId, organizationId)).thenReturn(Optional.empty());

        assertThat(service.findRun(organizationId, runId)).isEmpty();
    }

    /**
     * Purpose:
     * Proves that a live source of the organization is locked through the locking lookup and answers true.
     *
     * Bigger picture:
     * The evidence write relies on this lock to serialize with the source delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void lockLiveSource_liveSourceOfTheOrganization_locksItsRowAndAnswersTrue() {
        UUID sourceId = UUID.randomUUID();
        when(sourceRepository.findByIdAndOrganizationIdForUpdate(sourceId, organizationId))
                .thenReturn(Optional.of(BackupSource.builder().id(sourceId).build()));

        assertThat(service.lockLiveSource(organizationId, sourceId)).isTrue();
        verify(sourceRepository).findByIdAndOrganizationIdForUpdate(sourceId, organizationId);
    }

    /**
     * Purpose:
     * Proves that a deleted or foreign source answers false.
     *
     * Bigger picture:
     * The evidence write then refuses the run, so live evidence never cites a run that a delete hid.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void lockLiveSource_deletedOrForeignSource_answersFalse() {
        UUID sourceId = UUID.randomUUID();
        when(sourceRepository.findByIdAndOrganizationIdForUpdate(sourceId, organizationId))
                .thenReturn(Optional.empty());

        assertThat(service.lockLiveSource(organizationId, sourceId)).isFalse();
    }
}
