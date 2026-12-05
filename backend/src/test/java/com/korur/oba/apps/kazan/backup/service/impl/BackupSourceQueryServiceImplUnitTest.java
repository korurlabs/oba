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
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;

/**
 * The sort whitelist of the backup source query service: only the offered fields reach the database sort, the
 * default is by name, and every sort ends with name then id so the order stays stable.
 */
@ExtendWith(MockitoExtension.class)
class BackupSourceQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private BackupSourceRepository sourceRepository;

    @Mock
    private BackupSourceMapper sourceMapper;

    @Mock
    private BackupSourceValidator sourceValidator;

    @Mock
    private AzureConnectionQueryService connectionQueryService;

    private BackupSourceQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BackupSourceQueryServiceImpl(sourceRepository, sourceMapper, sourceValidator,
                connectionQueryService);
    }

    @SuppressWarnings("unchecked")
    private Sort sortOf(BackupSourceQueryRequest query) {
        when(sourceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());
        service.listSources(organizationId, query);
        ArgumentCaptor<Sort> sort = ArgumentCaptor.forClass(Sort.class);
        verify(sourceRepository).findAll(any(Specification.class), sort.capture());
        return sort.getValue();
    }

    private static BackupSourceQueryRequest query(String sortBy, String sortDirection) {
        BackupSourceQueryRequest query = new BackupSourceQueryRequest();
        query.setSortBy(sortBy);
        query.setSortDirection(sortDirection);
        return query;
    }

    @Test
    void listSources_noSort_ordersByNameThenIdAscending() {
        assertThat(sortOf(new BackupSourceQueryRequest()).toString()).isEqualTo("name: ASC,id: ASC");
    }

    @ParameterizedTest
    @ValueSource(strings = {"organizationId", "connectionId", "resourceId", "id", "lastError", "unknown", ""})
    @NullSource
    void listSources_fieldNotOffered_fallsBackToTheDefaultSort(String sortBy) {
        assertThat(sortOf(query(sortBy, "desc")).toString()).isEqualTo("name: ASC,id: ASC");
    }

    @ParameterizedTest
    @CsvSource({"status, asc, 'status: ASC,name: ASC,id: ASC'", "status, desc, 'status: DESC,name: ASC,id: ASC'",
            "lastBackupAt, DESC, 'lastBackupAt: DESC,name: ASC,id: ASC'",
            "lastSyncedAt, asc, 'lastSyncedAt: ASC,name: ASC,id: ASC'",
            "retentionDays, desc, 'retentionDays: DESC,name: ASC,id: ASC'",
            "createdAt, asc, 'createdAt: ASC,name: ASC,id: ASC'"})
    void listSources_offeredField_sortsByItThenNameThenId(String sortBy, String direction, String expected) {
        assertThat(sortOf(query(sortBy, direction)).toString()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"asc, 'name: ASC,id: ASC'", "desc, 'name: DESC,id: ASC'"})
    void listSources_name_sortsByNameThenId(String direction, String expected) {
        assertThat(sortOf(query("name", direction)).toString()).isEqualTo(expected);
    }

    @Test
    void listSources_sortByWithoutDirection_isAscending() {
        assertThat(sortOf(query("status", null)).toString()).isEqualTo("status: ASC,name: ASC,id: ASC");
    }
}
