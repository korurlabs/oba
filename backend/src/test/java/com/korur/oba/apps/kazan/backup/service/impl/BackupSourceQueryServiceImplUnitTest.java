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
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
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
import com.korur.oba.apps.kazan.backup.dto.projection.BackupSourceContainerCountProjection;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceDetailResponse;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceListResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupSourceContainer;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.helper.BackupSourceAssetReader;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceContainerMapperImpl;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapperImpl;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceContainerRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupVaultRepository;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.dto.response.AzureConnectionResponse;
import com.korur.oba.connect.azure.dto.response.AzureConnectionSubscriptionResponse;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the reads of backup sources: the sort whitelist of the list, the vault name and container count each row shows,
 * the detail with its connection, subscription, vault and containers, and the vault ids of the hourly job.
 *
 * Bigger picture:
 * Only the offered fields reach the database sort and every sort ends with name then id so the order stays stable. A
 * source of another organization must answer not found on the detail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Backup source reads")
class BackupSourceQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private BackupSourceRepository sourceRepository;

    @Mock
    private BackupVaultRepository vaultRepository;

    @Mock
    private BackupSourceContainerRepository containerRepository;

    @Mock
    private BackupSourceValidator sourceValidator;

    @Mock
    private AzureConnectionQueryService connectionQueryService;

    // Reads the assets of the sources; none of these sources is linked, so it answers empty maps.
    @Mock
    private BackupSourceAssetReader assetReader;

    // Finds the assets whose resource name matches a search.
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    private BackupSourceQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BackupSourceQueryServiceImpl(sourceRepository, vaultRepository, containerRepository,
                new BackupSourceMapperImpl(new BackupSourceContainerMapperImpl()), sourceValidator, assetReader,
                assetQueryService, connectionQueryService, new SortResolver(new LoggingService()), new LoggingService());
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

    private static BackupSource storageBlobSource(UUID vaultId) {
        BackupSource source = BackupSource.builder().system(BackupSystem.AZURE_STORAGE_BLOB).vaultId(vaultId)
                .name("files").resourceName("files").build();
        source.setId(UUID.randomUUID());
        return source;
    }

    private static BackupSource postgresSource() {
        BackupSource source = BackupSource.builder().system(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE).name("db")
                .resourceName("db").build();
        source.setId(UUID.randomUUID());
        return source;
    }

    private static BackupVault vault(String name) {
        BackupVault vault = BackupVault.builder().name(name).resourceGroup("backup").build();
        vault.setId(UUID.randomUUID());
        return vault;
    }

    @Nested
    @DisplayName("Listing sources")
    class ListSources {

        @Test
        @DisplayName("Without a sort the list is ordered by name then id ascending")
        void noSort_ordersByNameThenIdAscending() {
            // Act
            Sort sort = sortOf(new BackupSourceQueryRequest());

            // Assert
            assertThat(sort.toString()).isEqualTo("name: ASC,id: ASC");
        }

        @ParameterizedTest
        @ValueSource(strings = {"organizationId", "connectionId", "resourceId", "id", "lastError", "unknown", ""})
        @NullSource
        @DisplayName("A field that is not offered falls back to the default sort")
        void fieldNotOffered_fallsBackToTheDefaultSort(String sortBy) {
            // Act
            Sort sort = sortOf(query(sortBy, "desc"));

            // Assert
            assertThat(sort.toString()).isEqualTo("name: ASC,id: ASC");
        }

        @ParameterizedTest
        @CsvSource({"status, asc, 'status: ASC,name: ASC,id: ASC'", "status, desc, 'status: DESC,name: ASC,id: ASC'",
                "lastBackupAt, DESC, 'lastBackupAt: DESC,name: ASC,id: ASC'",
                "lastSyncedAt, asc, 'lastSyncedAt: ASC,name: ASC,id: ASC'",
                "retentionDays, desc, 'retentionDays: DESC,name: ASC,id: ASC'",
                "createdAt, asc, 'createdAt: ASC,name: ASC,id: ASC'"})
        @DisplayName("An offered field sorts by it, then name, then id")
        void offeredField_sortsByItThenNameThenId(String sortBy, String direction, String expected) {
            // Act
            Sort sort = sortOf(query(sortBy, direction));

            // Assert
            assertThat(sort.toString()).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource({"asc, 'name: ASC,id: ASC'", "desc, 'name: DESC,id: ASC'"})
        @DisplayName("Sorting by name keeps id as the tie breaker")
        void name_sortsByNameThenId(String direction, String expected) {
            // Act
            Sort sort = sortOf(query("name", direction));

            // Assert
            assertThat(sort.toString()).isEqualTo(expected);
        }

        @Test
        @DisplayName("A sort field without a direction is ascending")
        void sortByWithoutDirection_isAscending() {
            // Act
            Sort sort = sortOf(query("status", null));

            // Assert
            assertThat(sort.toString()).isEqualTo("status: ASC,name: ASC,id: ASC");
        }

        @Test
        @DisplayName("A row shows the vault name and the container count of its storage account, in one lookup each")
        @SuppressWarnings("unchecked")
        void storageAccount_showsVaultNameAndContainerCount() {
            // Arrange
            BackupVault vault = vault("prod-backups");
            BackupSource files = storageBlobSource(vault.getId());
            BackupSource database = postgresSource();
            when(sourceRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(files, database));
            when(vaultRepository.findByIdIn(Set.of(vault.getId()))).thenReturn(List.of(vault));
            BackupSourceContainerCountProjection count = mock(BackupSourceContainerCountProjection.class);
            when(count.getSourceId()).thenReturn(files.getId());
            when(count.getContainerCount()).thenReturn(5L);
            when(containerRepository.countBySourceIdIn(List.of(files.getId()))).thenReturn(List.of(count));

            // Act
            List<BackupSourceListResponse> rows = service.listSources(organizationId, new BackupSourceQueryRequest());

            // Assert
            assertThat(rows).hasSize(2);
            assertThat(rows.get(0).vaultName()).isEqualTo("prod-backups");
            assertThat(rows.get(0).containerCount()).isEqualTo(5);
            assertThat(rows.get(1).vaultName()).isNull();
            assertThat(rows.get(1).containerCount()).isNull();
        }

        @Test
        @DisplayName("A list of PostgreSQL servers reads no vault and counts no container")
        @SuppressWarnings("unchecked")
        void onlyPostgresServers_readsNoVaultAndCountsNoContainer() {
            // Arrange
            when(sourceRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(postgresSource()));

            // Act
            List<BackupSourceListResponse> rows = service.listSources(organizationId, new BackupSourceQueryRequest());

            // Assert
            assertThat(rows).hasSize(1);
            verify(vaultRepository, never()).findByIdIn(any());
            verify(containerRepository, never()).countBySourceIdIn(any());
        }

        @Test
        @DisplayName("A linked source shows its asset's summary and resource name, an unmatched one is marked as missing its asset")
        @SuppressWarnings("unchecked")
        void linkedAndUnmatchedSources_showTheirAssetState() {
            // Arrange: one source follows an asset, one is not matched yet.
            UUID assetId = UUID.randomUUID();
            BackupSource linked = postgresSource();
            linked.setAssetId(assetId);
            linked.setResourceName(null);
            BackupSource unmatched = postgresSource();
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).resourceName("asset-server").build();
            ComplianceAssetSummaryResponse summary =
                    new ComplianceAssetSummaryResponse(assetId, "KAST-01", "Server", ComplianceAssetLevel.HIGH);
            List<BackupSource> sources = List.of(linked, unmatched);
            when(sourceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(sources);
            when(assetReader.readAssetsOf(organizationId, sources)).thenReturn(Map.of(assetId, asset));
            when(assetReader.readAssetSummariesOf(organizationId, sources)).thenReturn(Map.of(assetId, summary));

            // Act
            List<BackupSourceListResponse> rows = service.listSources(organizationId, new BackupSourceQueryRequest());

            // Assert
            assertThat(rows.get(0).assetId()).isEqualTo(assetId);
            assertThat(rows.get(0).asset()).isEqualTo(summary);
            assertThat(rows.get(0).assetMissing()).isFalse();
            assertThat(rows.get(0).resourceName()).isEqualTo("asset-server");
            assertThat(rows.get(1).assetId()).isNull();
            assertThat(rows.get(1).asset()).isNull();
            assertThat(rows.get(1).assetMissing()).isTrue();
        }

        @Test
        @DisplayName("A search also asks the compliance domain for the assets whose resource name matches")
        @SuppressWarnings("unchecked")
        void search_asksForAssetsMatchingTheResourceName() {
            // Arrange
            UUID matchingAssetId = UUID.randomUUID();
            BackupSourceQueryRequest request = new BackupSourceQueryRequest();
            request.setSearch("prod-db");
            when(assetQueryService.getIdsByResourceNameSearch(organizationId, "prod-db"))
                    .thenReturn(List.of(matchingAssetId));
            when(sourceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            // Act
            service.listSources(organizationId, request);

            // Assert
            verify(assetQueryService).getIdsByResourceNameSearch(organizationId, "prod-db");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   "})
        @NullSource
        @DisplayName("Without a search no asset is read")
        @SuppressWarnings("unchecked")
        void noSearch_readsNoAsset(String search) {
            // Arrange
            BackupSourceQueryRequest request = new BackupSourceQueryRequest();
            request.setSearch(search);
            when(sourceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            // Act
            service.listSources(organizationId, request);

            // Assert
            verify(assetQueryService, never()).getIdsByResourceNameSearch(any(), anyString());
        }
    }

    @Nested
    @DisplayName("Reading a source detail")
    class GetSourceDetail {

        private AzureConnectionResponse connectionListing(UUID subscriptionId, String subscriptionName) {
            AzureConnectionResponse connection = mock(AzureConnectionResponse.class);
            when(connection.name()).thenReturn("Production");
            when(connection.subscriptions()).thenReturn(
                    List.of(new AzureConnectionSubscriptionResponse(subscriptionId, subscriptionName, "Enabled")));
            return connection;
        }

        @Test
        @DisplayName("A storage account detail shows the connection and subscription names, the vault and the containers")
        void storageAccount_showsConnectionSubscriptionVaultAndContainers() {
            // Arrange
            UUID subscriptionId = UUID.randomUUID();
            UUID connectionId = UUID.randomUUID();
            BackupVault vault = vault("prod-backups");
            BackupSource source = storageBlobSource(vault.getId());
            source.setConnectionId(connectionId);
            source.setSubscriptionId(subscriptionId);
            BackupSourceContainer container = BackupSourceContainer.builder().name("invoices").inVaultCopy(true)
                    .build();
            container.setId(UUID.randomUUID());
            when(sourceValidator.ensureSourceExists(organizationId, source.getId())).thenReturn(source);
            AzureConnectionResponse connection = connectionListing(subscriptionId, "Prod subscription");
            when(connectionQueryService.getConnection(organizationId, connectionId)).thenReturn(connection);
            when(vaultRepository.findById(vault.getId())).thenReturn(java.util.Optional.of(vault));
            when(containerRepository.findBySourceIdOrderByNameAsc(source.getId())).thenReturn(List.of(container));

            // Act
            BackupSourceDetailResponse detail = service.getSourceDetail(organizationId, source.getId());

            // Assert
            assertThat(detail.connectionName()).isEqualTo("Production");
            assertThat(detail.subscriptionName()).isEqualTo("Prod subscription");
            assertThat(detail.vaultName()).isEqualTo("prod-backups");
            assertThat(detail.containerCount()).isEqualTo(1);
            assertThat(detail.containers()).singleElement().satisfies(summary ->
                    assertThat(summary.name()).isEqualTo("invoices"));
        }

        @Test
        @DisplayName("A subscription the connection no longer lists has no name")
        void subscriptionNoLongerListed_hasNoName() {
            // Arrange
            UUID connectionId = UUID.randomUUID();
            BackupSource source = postgresSource();
            source.setConnectionId(connectionId);
            source.setSubscriptionId(UUID.randomUUID());
            when(sourceValidator.ensureSourceExists(organizationId, source.getId())).thenReturn(source);
            AzureConnectionResponse connection = connectionListing(UUID.randomUUID(), "Other");
            when(connectionQueryService.getConnection(organizationId, connectionId)).thenReturn(connection);
            when(containerRepository.findBySourceIdOrderByNameAsc(source.getId())).thenReturn(List.of());

            // Act
            BackupSourceDetailResponse detail = service.getSourceDetail(organizationId, source.getId());

            // Assert
            assertThat(detail.subscriptionName()).isNull();
            assertThat(detail.vaultName()).isNull();
            assertThat(detail.containerCount()).isNull();
            verify(vaultRepository, never()).findById(any());
        }

        @Test
        @DisplayName("A linked source's detail shows its asset summary and takes the subscription from the asset")
        void linkedSource_showsAssetSummaryAndAssetSubscription() {
            // Arrange
            UUID assetId = UUID.randomUUID();
            UUID connectionId = UUID.randomUUID();
            UUID subscriptionId = UUID.randomUUID();
            BackupSource source = postgresSource();
            source.setConnectionId(connectionId);
            source.setAssetId(assetId);
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).resourceName("asset-server")
                    .subscriptionId(subscriptionId).build();
            ComplianceAssetSummaryResponse summary =
                    new ComplianceAssetSummaryResponse(assetId, "KAST-01", "Server", ComplianceAssetLevel.HIGH);
            when(sourceValidator.ensureSourceExists(organizationId, source.getId())).thenReturn(source);
            when(assetReader.readAssetsOf(organizationId, List.of(source))).thenReturn(Map.of(assetId, asset));
            when(assetReader.readAssetSummariesOf(organizationId, List.of(source)))
                    .thenReturn(Map.of(assetId, summary));
            AzureConnectionResponse connection = connectionListing(subscriptionId, "Asset subscription");
            when(connectionQueryService.getConnection(organizationId, connectionId)).thenReturn(connection);
            when(containerRepository.findBySourceIdOrderByNameAsc(source.getId())).thenReturn(List.of());

            // Act
            BackupSourceDetailResponse detail = service.getSourceDetail(organizationId, source.getId());

            // Assert
            assertThat(detail.assetId()).isEqualTo(assetId);
            assertThat(detail.asset()).isEqualTo(summary);
            assertThat(detail.assetMissing()).isFalse();
            assertThat(detail.resourceName()).isEqualTo("asset-server");
            assertThat(detail.subscriptionName()).isEqualTo("Asset subscription");
        }

        @Test
        @DisplayName("A source of another organization answers not found and reads nothing else")
        void sourceOfAnotherOrganization_throwsNotFound() {
            // Arrange
            UUID sourceId = UUID.randomUUID();
            when(sourceValidator.ensureSourceExists(organizationId, sourceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> service.getSourceDetail(organizationId, sourceId))
                    .isInstanceOf(NotFoundException.class);
            verify(connectionQueryService, never()).getConnection(any(), any());
        }
    }

    @Nested
    @DisplayName("Listing the names of the sources that follow an asset")
    class ListSourceNamesByAssetId {

        @Test
        @DisplayName("The live sources of the asset are named, scoped to the organization")
        void assetWithSources_returnsTheirNames() {
            // Arrange
            UUID assetId = UUID.randomUUID();
            when(sourceRepository.findNamesByOrganizationIdAndAssetId(organizationId, assetId))
                    .thenReturn(List.of("Prod DB", "Dev DB"));

            // Act
            List<String> names = service.listSourceNamesByAssetId(organizationId, assetId);

            // Assert
            assertThat(names).containsExactly("Prod DB", "Dev DB");
        }

        @Test
        @DisplayName("An asset no source follows has no names")
        void assetWithoutSources_returnsNoNames() {
            // Arrange
            UUID assetId = UUID.randomUUID();
            when(sourceRepository.findNamesByOrganizationIdAndAssetId(organizationId, assetId)).thenReturn(List.of());

            // Act
            List<String> names = service.listSourceNamesByAssetId(organizationId, assetId);

            // Assert
            assertThat(names).isEmpty();
        }
    }

    @Nested
    @DisplayName("Listing source and vault ids")
    class ListIds {

        @Test
        @DisplayName("The hourly job gets every source id")
        void listSourceIds_returnsEverySourceId() {
            // Arrange
            List<UUID> ids = List.of(UUID.randomUUID(), UUID.randomUUID());
            when(sourceRepository.findAllIds()).thenReturn(ids);

            // Act
            List<UUID> sourceIds = service.listSourceIds();

            // Assert
            assertThat(sourceIds).isEqualTo(ids);
        }

        @Test
        @DisplayName("The hourly job gets every followed vault id")
        void listVaultIds_returnsEveryFollowedVaultId() {
            // Arrange
            List<UUID> ids = List.of(UUID.randomUUID());
            when(vaultRepository.findAllIds()).thenReturn(ids);

            // Act
            List<UUID> vaultIds = service.listVaultIds();

            // Assert
            assertThat(vaultIds).isEqualTo(ids);
        }
    }
}
