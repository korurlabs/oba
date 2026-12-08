package com.korur.oba.apps.kazan.backup.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.connect.azure.dto.AzureResourceId;

/**
 * Purpose:
 * Pins how backup sources read their compliance assets: one query per kind for a list, and the Azure resource a
 * check reads for a linked or an unmatched source.
 *
 * Bigger picture:
 * The asset is the only source of truth for a linked source's Azure resource id, so a wrong read would check the
 * wrong server or hide an asset that was removed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the assets of backup sources")
class BackupSourceAssetReaderUnitTest {

    // The organization of the sources.
    private final UUID organizationId = UUID.randomUUID();

    // Reads the assets and their summaries.
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    // Builds the resource id of an unmatched source.
    @Mock
    private BackupSourceMapper sourceMapper;

    // Refuses an asset whose id cannot be read.
    @Mock
    private BackupSourceValidator sourceValidator;

    // The helper under test.
    @InjectMocks
    private BackupSourceAssetReader reader;

    private BackupSource aSourceWithAsset(UUID assetId) {
        BackupSource source = BackupSource.builder().organizationId(organizationId).assetId(assetId).name("db")
                .build();
        source.setId(UUID.randomUUID());
        return source;
    }

    @Nested
    @DisplayName("Reading the assets of a list of sources")
    class ReadAssetsOf {

        @Test
        @DisplayName("Each asset is asked once, unmatched sources add nothing")
        void sourcesSharingAnAsset_askEachAssetOnce() {
            // Arrange: two sources on one asset, one on another, one unmatched.
            UUID firstAssetId = UUID.randomUUID();
            UUID secondAssetId = UUID.randomUUID();
            List<BackupSource> sources = List.of(aSourceWithAsset(firstAssetId), aSourceWithAsset(firstAssetId),
                    aSourceWithAsset(secondAssetId), aSourceWithAsset(null));
            ComplianceAsset asset = ComplianceAsset.builder().id(firstAssetId).build();
            ArgumentCaptor<Collection<UUID>> asked = ArgumentCaptor.forClass(Collection.class);
            when(assetQueryService.getEntitiesByIds(eq(organizationId), asked.capture()))
                    .thenReturn(Map.of(firstAssetId, asset));

            // Act
            Map<UUID, ComplianceAsset> assets = reader.readAssetsOf(organizationId, sources);

            // Assert
            assertThat(assets).containsOnlyKeys(firstAssetId).containsValue(asset);
            assertThat(asked.getValue()).containsExactly(firstAssetId, secondAssetId);
        }

        @Test
        @DisplayName("Sources that are all unmatched ask for no asset")
        void unmatchedSourcesOnly_askNoAsset() {
            // Arrange
            when(assetQueryService.getEntitiesByIds(organizationId, Set.of())).thenReturn(Map.of());

            // Act
            Map<UUID, ComplianceAsset> assets = reader.readAssetsOf(organizationId, List.of(aSourceWithAsset(null)));

            // Assert
            assertThat(assets).isEmpty();
        }
    }

    @Nested
    @DisplayName("Reading the summaries of the assets of a list of sources")
    class ReadAssetSummariesOf {

        @Test
        @DisplayName("The summaries are read for the assets of the sources, each once")
        void sourcesWithAssets_returnTheirSummaries() {
            // Arrange
            UUID assetId = UUID.randomUUID();
            ComplianceAssetSummaryResponse summary =
                    new ComplianceAssetSummaryResponse(assetId, "KAST-01", "Server", ComplianceAssetLevel.HIGH);
            ArgumentCaptor<Collection<UUID>> asked = ArgumentCaptor.forClass(Collection.class);
            when(assetQueryService.getAssetSummariesByIds(eq(organizationId),
                    asked.capture())).thenReturn(Map.of(assetId, summary));

            // Act
            Map<UUID, ComplianceAssetSummaryResponse> summaries = reader.readAssetSummariesOf(organizationId,
                    List.of(aSourceWithAsset(assetId), aSourceWithAsset(assetId), aSourceWithAsset(null)));

            // Assert
            assertThat(summaries).containsEntry(assetId, summary);
            assertThat(asked.getValue()).containsExactly(assetId);
        }
    }

    @Nested
    @DisplayName("Reading the Azure server a check of a PostgreSQL source uses")
    class PostgresServerOf {

        @Test
        @DisplayName("A linked source is read by the id of its asset, in the source's organization")
        void linkedSource_isReadThroughItsAsset() {
            // Arrange
            UUID assetId = UUID.randomUUID();
            BackupSource source = aSourceWithAsset(assetId);
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).externalId("/r").build();
            AzureResourceId resource = new AzureResourceId(UUID.randomUUID(), "rg", "Microsoft.DBforPostgreSQL",
                    "flexibleServers", "db", null);
            when(assetQueryService.getEntitiesByIds(organizationId, List.of(assetId)))
                    .thenReturn(Map.of(assetId, asset));
            when(sourceValidator.ensureAssetResourceIdReadable(source, asset)).thenReturn(resource);

            // Act
            AzureResourceId server = reader.postgresServerOf(source);

            // Assert
            assertThat(server).isSameAs(resource);
            verifyNoInteractions(sourceMapper);
        }

        @Test
        @DisplayName("A linked source whose asset cannot be read is passed on as missing for the validator to refuse")
        void linkedSourceWithoutReadableAsset_passesNullToTheValidator() {
            // Arrange
            UUID assetId = UUID.randomUUID();
            BackupSource source = aSourceWithAsset(assetId);
            when(assetQueryService.getEntitiesByIds(organizationId, List.of(assetId))).thenReturn(Map.of());
            AzureResourceId resource = new AzureResourceId(UUID.randomUUID(), "rg", "n", "t", "db", null);
            when(sourceValidator.ensureAssetResourceIdReadable(source, null)).thenReturn(resource);

            // Act
            AzureResourceId server = reader.postgresServerOf(source);

            // Assert
            assertThat(server).isSameAs(resource);
            verify(sourceValidator).ensureAssetResourceIdReadable(source, null);
        }

        @Test
        @DisplayName("An unmatched source is read by its own copied parts, without asking for an asset")
        void unmatchedSource_isReadByItsOwnParts() {
            // Arrange
            BackupSource source = aSourceWithAsset(null);
            AzureResourceId resource = new AzureResourceId(UUID.randomUUID(), "rg", "n", "t", "db", null);
            when(sourceMapper.toResourceId(source)).thenReturn(resource);

            // Act
            AzureResourceId server = reader.postgresServerOf(source);

            // Assert
            assertThat(server).isSameAs(resource);
            verifyNoInteractions(assetQueryService, sourceValidator);
        }
    }
}
