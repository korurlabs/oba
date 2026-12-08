package com.korur.oba.apps.kazan.backup.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins when a source discovery had not matched is linked to its asset.
 *
 * Bigger picture:
 * The list of unmatched sources drains only through this helper, so a wrong match would point a source at an asset
 * of another kind or steal an asset another live source already follows.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Linking an unmatched backup source to its asset")
class BackupSourceAssetLinkerUnitTest {

    // The organization of the source.
    private final UUID organizationId = UUID.randomUUID();

    // Finds the asset of a resource id.
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    // Tells whether another live source follows the asset.
    @Mock
    private BackupSourceRepository sourceRepository;

    // Takes the link logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The helper under test.
    @InjectMocks
    private BackupSourceAssetLinker linker;

    private BackupSource anUnlinkedSource(String resourceId) {
        BackupSource source = BackupSource.builder().organizationId(organizationId)
                .system(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE).resourceId(resourceId).name("db").build();
        source.setId(UUID.randomUUID());
        return source;
    }

    private static ComplianceAsset anAssetWithId(String externalId) {
        return ComplianceAsset.builder().id(UUID.randomUUID()).externalId(externalId)
                .resourceType(ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER).build();
    }

    @Nested
    @DisplayName("Linking a source when its asset is found")
    class LinkWhenUnlinked {

        @Test
        @DisplayName("A free asset holding the lower-cased resource id is linked")
        void freeAssetFound_linksTheSource() {
            // Arrange: the source holds a mixed-case id; the asset is stored lower case and no source follows it.
            BackupSource source = anUnlinkedSource("  /Subscriptions/S/Server-A ");
            ComplianceAsset asset = anAssetWithId("/subscriptions/s/server-a");
            when(assetQueryService.getEntitiesByExternalIds(organizationId, List.of("/subscriptions/s/server-a"),
                    List.of(ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER)))
                    .thenReturn(Map.of("/subscriptions/s/server-a", asset));
            when(sourceRepository.existsByOrganizationIdAndAssetId(organizationId, asset.getId())).thenReturn(false);

            // Act
            boolean linked = linker.linkWhenUnlinked(source);

            // Assert
            assertThat(linked).isTrue();
            assertThat(source.getAssetId()).isEqualTo(asset.getId());
        }

        @Test
        @DisplayName("A source that already has an asset is left alone without a lookup")
        void sourceAlreadyLinked_isLeftAlone() {
            // Arrange
            BackupSource source = anUnlinkedSource("/r");
            UUID existingAssetId = UUID.randomUUID();
            source.setAssetId(existingAssetId);

            // Act
            boolean linked = linker.linkWhenUnlinked(source);

            // Assert
            assertThat(linked).isFalse();
            assertThat(source.getAssetId()).isEqualTo(existingAssetId);
            verifyNoInteractions(assetQueryService, sourceRepository);
        }

        @Test
        @DisplayName("A source without its own resource id has nothing to match")
        void sourceWithoutResourceId_isLeftAlone() {
            // Arrange
            BackupSource source = anUnlinkedSource(null);

            // Act
            boolean linked = linker.linkWhenUnlinked(source);

            // Assert
            assertThat(linked).isFalse();
            assertThat(source.getAssetId()).isNull();
            verifyNoInteractions(assetQueryService, sourceRepository);
        }

        @Test
        @DisplayName("A resource discovery has not found yet leaves the source unlinked")
        void assetNotDiscovered_isLeftUnlinked() {
            // Arrange
            BackupSource source = anUnlinkedSource("/r");
            when(assetQueryService.getEntitiesByExternalIds(any(), anyCollection(), anyCollection()))
                    .thenReturn(Map.of());

            // Act
            boolean linked = linker.linkWhenUnlinked(source);

            // Assert
            assertThat(linked).isFalse();
            assertThat(source.getAssetId()).isNull();
            verifyNoInteractions(sourceRepository);
        }

        @Test
        @DisplayName("An asset another live source follows is not taken")
        void assetFollowedByAnotherSource_isNotTaken() {
            // Arrange
            BackupSource source = anUnlinkedSource("/r");
            ComplianceAsset asset = anAssetWithId("/r");
            when(assetQueryService.getEntitiesByExternalIds(any(), anyCollection(), anyCollection()))
                    .thenReturn(Map.of("/r", asset));
            when(sourceRepository.existsByOrganizationIdAndAssetId(organizationId, asset.getId())).thenReturn(true);

            // Act
            boolean linked = linker.linkWhenUnlinked(source);

            // Assert
            assertThat(linked).isFalse();
            assertThat(source.getAssetId()).isNull();
        }

        @Test
        @DisplayName("A storage blob source is matched against storage account assets")
        void storageBlobSource_isMatchedByTheSystemAssetType() {
            // Arrange
            BackupSource source = anUnlinkedSource("/s");
            source.setSystem(BackupSystem.AZURE_STORAGE_BLOB);
            when(assetQueryService.getEntitiesByExternalIds(organizationId, List.of("/s"),
                    List.of(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT))).thenReturn(Map.of());

            // Act
            boolean linked = linker.linkWhenUnlinked(source);

            // Assert
            assertThat(linked).isFalse();
            verify(assetQueryService).getEntitiesByExternalIds(organizationId, List.of("/s"),
                    List.of(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT));
        }
    }
}
