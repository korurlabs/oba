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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The sort whitelist of the backup source query service: only the offered fields reach the database sort, the
 * default is by name, and every sort ends with name then id so the order stays stable. The connection names come
 * from one lookup of the connections the sources read through.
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
                connectionQueryService, new SortResolver(new LoggingService()));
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

    private static BackupSource sourceOn(UUID connectionId) {
        return BackupSource.builder().connectionId(connectionId).build();
    }

    @Test
    @SuppressWarnings("unchecked")
    void listSources_resolvesTheNamesOfTheSourcesConnectionsInOneLookup() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        List<BackupSource> sources = List.of(sourceOn(first), sourceOn(second), sourceOn(first));
        Map<UUID, String> names = Map.of(first, "Production", second, "Staging");
        when(sourceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(sources);
        when(connectionQueryService.getConnectionNames(organizationId, Set.of(first, second))).thenReturn(names);

        service.listSources(organizationId, new BackupSourceQueryRequest());

        verify(connectionQueryService).getConnectionNames(organizationId, Set.of(first, second));
        verify(connectionQueryService, never()).listConnections(any());
        verify(sourceMapper).toResponses(sources, names);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listSources_noSource_looksUpNoName() {
        when(sourceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertThat(service.listSources(organizationId, new BackupSourceQueryRequest())).isEmpty();
        verify(connectionQueryService, never()).getConnectionNames(any(), any());
    }

    @Test
    void getSource_resolvesTheNameOfItsConnectionOnly() {
        UUID connectionId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        BackupSource source = sourceOn(connectionId);
        when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);
        when(connectionQueryService.getConnectionNames(organizationId, List.of(connectionId)))
                .thenReturn(Map.of(connectionId, "Production"));

        service.getSource(organizationId, sourceId);

        verify(sourceMapper).toResponse(source, "Production");
    }
}
