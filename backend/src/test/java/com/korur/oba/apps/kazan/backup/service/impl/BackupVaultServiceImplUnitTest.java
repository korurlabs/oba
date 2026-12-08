package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultDiscoveryResult;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowed;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceContainerMapperImpl;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapperImpl;
import com.korur.oba.apps.kazan.backup.mapper.BackupVaultMapperImpl;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupVaultRepository;
import com.korur.oba.apps.kazan.backup.validator.BackupVaultValidator;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins the writes of a followed Azure Backup vault: following it once, adding a source per storage account it backs up,
 * and storing a refused discovery.
 *
 * Bigger picture:
 * A removed source must stay removed when the hourly job discovers the vault, and come back only when an admin adds the
 * vault again. A storage account is followed once however many vaults back it up.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Backup vault writes")
class BackupVaultServiceImplUnitTest {

    // The moment of every discovery in these tests.
    private static final Instant NOW = Instant.parse("2026-12-08T09:00:00Z");

    private static final UUID SUBSCRIPTION_ID = UUID.randomUUID();

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID vaultId = UUID.randomUUID();

    @Mock
    private BackupVaultRepository vaultRepository;

    @Mock
    private BackupSourceRepository sourceRepository;

    @Mock
    private BackupVaultValidator vaultValidator;

    // The asset inventory: it holds every storage account except the ones named "missing".
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    @Mock
    private LoggingService loggingService;

    private BackupVaultServiceImpl service;

    @BeforeEach
    void setUp() {
        BackupSourceMapperImpl sourceMapper = new BackupSourceMapperImpl(new BackupSourceContainerMapperImpl());
        service = new BackupVaultServiceImpl(vaultRepository, sourceRepository, new BackupVaultMapperImpl(sourceMapper),
                sourceMapper, assetQueryService, vaultValidator, loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(assetQueryService.getEntitiesByExternalIds(eq(organizationId), anyCollection(),
                eq(List.of(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT))))
                .thenAnswer(invocation -> inventoryOf(invocation.getArgument(1)));
    }

    // The same account always maps to the same asset id, so a test can name the asset of an account.
    private static UUID assetIdOf(String account) {
        return UUID.nameUUIDFromBytes(accountId(account).toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, ComplianceAsset> inventoryOf(Collection<String> externalIds) {
        Map<String, ComplianceAsset> assets = new HashMap<>();
        for (String externalId : externalIds) {
            if (externalId.endsWith("/missing")) {
                continue;
            }
            String account = externalId.substring(externalId.lastIndexOf('/') + 1);
            ComplianceAsset asset = ComplianceAsset.builder().id(assetIdOf(account)).organizationId(organizationId)
                    .externalId(externalId).resourceName(account).status(ComplianceAssetStatus.ACTIVE)
                    .resourceType(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT).build();
            assets.put(externalId, asset);
        }
        return assets;
    }

    private static String accountId(String name) {
        return "/subscriptions/" + SUBSCRIPTION_ID + "/resourceGroups/files/providers/Microsoft.Storage/"
                + "storageAccounts/" + name;
    }

    private static AzureBackupInstancePayload blobInstance(String account) {
        return new AzureBackupInstancePayload("/instances/" + account, account,
                AzureResourceManagerConstant.STORAGE_BLOB_DATASOURCE_TYPE, accountId(account), account, "/policy",
                true, List.of(), true, List.of());
    }

    private BackupVault followedVault() {
        BackupVault vault = BackupVault.builder().organizationId(organizationId).connectionId(connectionId)
                .resourceId("/vault").subscriptionId(SUBSCRIPTION_ID).resourceGroup("backup").name("prod-backups")
                .lastError("AZR_UPS_005").build();
        vault.setId(vaultId);
        return vault;
    }

    private void stubFollowedVaultWithNothingFollowed(BackupVault vault) {
        when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault);
        when(sourceRepository.findResourceIdsByOrganizationId(organizationId)).thenReturn(List.of());
        when(sourceRepository.findNamesByOrganizationId(organizationId)).thenReturn(List.of());
    }

    @SuppressWarnings("unchecked")
    private List<BackupSource> savedSources() {
        ArgumentCaptor<List<BackupSource>> saved = ArgumentCaptor.forClass(List.class);
        verify(sourceRepository).saveAll(saved.capture());
        return saved.getValue();
    }

    @Nested
    @DisplayName("Following a vault")
    class RecordVaultFollowed {

        private final User user = User.builder().build();

        private final AzureResourceId vault = new AzureResourceId(SUBSCRIPTION_ID, "backup",
                "Microsoft.DataProtection", "backupVaults", "prod-backups", null);

        @Test
        @DisplayName("A vault not followed yet is saved for the organization and answered as followed now")
        void vaultNotFollowedYet_isSavedAndFollowedNow() {
            // Arrange
            user.setId(UUID.randomUUID());
            when(vaultRepository.findByOrganizationIdAndResourceIdIgnoreCase(organizationId, "/vault"))
                    .thenReturn(Optional.empty());
            when(vaultRepository.saveAndFlush(any(BackupVault.class))).thenAnswer(invocation -> {
                BackupVault saved = invocation.getArgument(0);
                saved.setId(vaultId);
                return saved;
            });

            // Act
            BackupVaultFollowed followed = service.recordVaultFollowed(user, organizationId, connectionId, vault,
                    "/vault");

            // Assert
            assertThat(followed).isEqualTo(new BackupVaultFollowed(vaultId, true));
            ArgumentCaptor<BackupVault> saved = ArgumentCaptor.forClass(BackupVault.class);
            verify(vaultRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(saved.getValue().getConnectionId()).isEqualTo(connectionId);
            assertThat(saved.getValue().getResourceId()).isEqualTo("/vault");
            assertThat(saved.getValue().getName()).isEqualTo("prod-backups");
            assertThat(saved.getValue().getResourceGroup()).isEqualTo("backup");
            assertThat(saved.getValue().getCreatedById()).isEqualTo(user.getId());
        }

        @Test
        @DisplayName("A vault the organization already follows is kept as it is and answered as not followed now")
        void vaultAlreadyFollowed_isKept() {
            // Arrange
            when(vaultRepository.findByOrganizationIdAndResourceIdIgnoreCase(organizationId, "/vault"))
                    .thenReturn(Optional.of(followedVault()));

            // Act
            BackupVaultFollowed followed = service.recordVaultFollowed(user, organizationId, connectionId, vault,
                    "/vault");

            // Assert
            assertThat(followed).isEqualTo(new BackupVaultFollowed(vaultId, false));
            verify(vaultRepository, never()).saveAndFlush(any(BackupVault.class));
        }
    }

    @Nested
    @DisplayName("Recording the instances a vault backs up")
    class RecordDiscoveredInstances {

        @Test
        @DisplayName("A blob backup instance becomes a pending storage account source named after the account")
        void blobInstance_becomesPendingStorageBlobSource() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(blobInstance("prodfilessa")), false);

            // Assert
            assertThat(savedSources()).singleElement().satisfies(source -> {
                assertThat(source.getSystem()).isEqualTo(BackupSystem.AZURE_STORAGE_BLOB);
                assertThat(source.getName()).isEqualTo("prodfilessa");
                assertThat(source.getAssetId()).isEqualTo(assetIdOf("prodfilessa"));
                assertThat(source.getResourceId()).isNull();
                assertThat(source.getBackupInstanceId()).isEqualTo("/instances/prodfilessa");
                assertThat(source.getVaultId()).isEqualTo(vaultId);
                assertThat(source.getOrganizationId()).isEqualTo(organizationId);
                assertThat(source.getConnectionId()).isEqualTo(connectionId);
                assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.PENDING);
                assertThat(source.getCreatedById()).isNull();
            });
        }

        @Test
        @DisplayName("The ids of the sources added are returned")
        void sourcesAdded_returnTheirIds() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());
            UUID savedId = UUID.randomUUID();
            when(sourceRepository.saveAll(any())).thenAnswer(invocation -> {
                List<BackupSource> sources = invocation.getArgument(0);
                sources.get(0).setId(savedId);
                return sources;
            });

            // Act
            BackupVaultDiscoveryResult discovery = service.recordDiscoveredInstances(vaultId,
                    List.of(blobInstance("prodfilessa")), false);

            // Assert
            assertThat(discovery.sourcesAdded()).containsExactly(savedId);
            assertThat(discovery.resourcesNotInInventory()).isEmpty();
        }

        @Test
        @DisplayName("An instance that is not a blob backup, or names no storage account, adds no source")
        void notBlobInstances_addNoSource() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());
            AzureBackupInstancePayload disk = new AzureBackupInstancePayload("/instances/disk", "disk",
                    "Microsoft.Compute/disks", "/disk", "disk", "/policy", true, List.of(), false, List.of());
            AzureBackupInstancePayload noResource = new AzureBackupInstancePayload("/instances/x", "x",
                    AzureResourceManagerConstant.STORAGE_BLOB_DATASOURCE_TYPE, null, null, "/policy", true,
                    List.of(), false, List.of());

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(disk, noResource), false);

            // Assert
            assertThat(savedSources()).isEmpty();
        }

        @Test
        @DisplayName("A storage account the organization already follows, in any letter case, adds no second source")
        void accountAlreadyFollowed_addsNoSecondSource() {
            // Arrange
            BackupVault vault = followedVault();
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault);
            when(sourceRepository.findResourceIdsByOrganizationId(organizationId))
                    .thenReturn(List.of(accountId("prodfilessa").toUpperCase()));
            when(sourceRepository.findNamesByOrganizationId(organizationId)).thenReturn(List.of());
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(blobInstance("prodfilessa")), false);

            // Assert
            assertThat(savedSources()).isEmpty();
        }

        @Test
        @DisplayName("An instance whose source was removed stays removed for the hourly discovery")
        void removedInstance_staysRemovedWithoutIncludeRemoved() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of("/INSTANCES/PRODFILESSA"));

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(blobInstance("prodfilessa")), false);

            // Assert
            assertThat(savedSources()).isEmpty();
        }

        @Test
        @DisplayName("An instance whose source was removed comes back when the admin adds the vault again")
        void removedInstance_comesBackWithIncludeRemoved() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(blobInstance("prodfilessa")), true);

            // Assert
            assertThat(savedSources()).singleElement().satisfies(source ->
                    assertThat(source.getName()).isEqualTo("prodfilessa"));
            verify(sourceRepository, never()).findBackupInstanceIdsEverFollowedByOrganizationId(any());
        }

        @Test
        @DisplayName("A name already taken in the organization gets the vault name in brackets")
        void nameTaken_getsTheVaultNameInBrackets() {
            // Arrange
            BackupVault vault = followedVault();
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault);
            when(sourceRepository.findResourceIdsByOrganizationId(organizationId)).thenReturn(List.of());
            when(sourceRepository.findNamesByOrganizationId(organizationId)).thenReturn(List.of("prodfilessa"));
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(blobInstance("prodfilessa")), false);

            // Assert
            assertThat(savedSources()).singleElement().satisfies(source ->
                    assertThat(source.getName()).isEqualTo("prodfilessa (prod-backups)"));
        }

        @Test
        @DisplayName("An instance whose account name and bracketed name are both taken is left out")
        void bothNamesTaken_isLeftOut() {
            // Arrange
            BackupVault vault = followedVault();
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault);
            when(sourceRepository.findResourceIdsByOrganizationId(organizationId)).thenReturn(List.of());
            when(sourceRepository.findNamesByOrganizationId(organizationId))
                    .thenReturn(List.of("prodfilessa", "prodfilessa (prod-backups)"));
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(blobInstance("prodfilessa")), false);

            // Assert
            assertThat(savedSources()).isEmpty();
        }

        @Test
        @DisplayName("Two instances of one storage account add one source")
        void twoInstancesOfOneAccount_addOneSource() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());
            AzureBackupInstancePayload first = blobInstance("prodfilessa");
            AzureBackupInstancePayload second = new AzureBackupInstancePayload("/instances/second", "second",
                    AzureResourceManagerConstant.STORAGE_BLOB_DATASOURCE_TYPE, accountId("prodfilessa"),
                    "prodfilessa", "/policy", true, List.of(), true, List.of());

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(first, second), false);

            // Assert
            assertThat(savedSources()).hasSize(1);
        }

        @Test
        @DisplayName("A storage account the asset inventory does not hold adds no source and is reported on the vault")
        void accountNotInInventory_addsNoSourceAndIsReported() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());

            // Act
            BackupVaultDiscoveryResult discovery =
                    service.recordDiscoveredInstances(vaultId, List.of(blobInstance("missing")), false);

            // Assert
            assertThat(savedSources()).isEmpty();
            assertThat(discovery.resourcesNotInInventory()).containsExactly(accountId("missing"));
            assertThat(vault.getLastError())
                    .isEqualTo(ExceptionDomainKazanError.STA_BACKUP_VAULT_RESOURCES_NOT_IN_INVENTORY.getCode());
        }

        @Test
        @DisplayName("A retired storage account asset adds no source and is reported like one missing from the inventory")
        void retiredAsset_addsNoSourceAndIsReported() {
            // Arrange: the inventory holds the account, but retired.
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());
            ComplianceAsset retired = ComplianceAsset.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .externalId(accountId("retiredsa").toLowerCase(Locale.ROOT)).resourceName("retiredsa")
                    .status(ComplianceAssetStatus.RETIRED)
                    .resourceType(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT).build();
            when(assetQueryService.getEntitiesByExternalIds(eq(organizationId), anyCollection(),
                    eq(List.of(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT))))
                    .thenReturn(Map.of(retired.getExternalId(), retired));

            // Act
            BackupVaultDiscoveryResult discovery =
                    service.recordDiscoveredInstances(vaultId, List.of(blobInstance("retiredsa")), false);

            // Assert
            assertThat(savedSources()).isEmpty();
            assertThat(discovery.resourcesNotInInventory()).containsExactly(accountId("retiredsa"));
            assertThat(vault.getLastError()).isEqualTo("KAZ_STA_039");
        }

        @Test
        @DisplayName("A storage account whose asset a live source follows gets no second source and is not reported")
        void assetFollowedByLiveSource_addsNoSecondSource() {
            // Arrange
            BackupVault vault = followedVault();
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault);
            when(sourceRepository.findAssetIdsByOrganizationId(organizationId))
                    .thenReturn(List.of(assetIdOf("prodfilessa")));
            when(sourceRepository.findResourceIdsByOrganizationId(organizationId)).thenReturn(List.of());
            when(sourceRepository.findNamesByOrganizationId(organizationId)).thenReturn(List.of());
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());

            // Act
            BackupVaultDiscoveryResult discovery =
                    service.recordDiscoveredInstances(vaultId, List.of(blobInstance("prodfilessa")), false);

            // Assert: the account is followed, so nothing is created and nothing is missing from the inventory.
            assertThat(savedSources()).isEmpty();
            assertThat(discovery.resourcesNotInInventory()).isEmpty();
            assertThat(vault.getLastError()).isNull();
        }

        @Test
        @DisplayName("A storage account held by a legacy source with its own resource id gets no second source")
        void accountHeldByLegacySource_addsNoSecondSource() {
            // Arrange: the legacy source stores the id in its own case.
            BackupVault vault = followedVault();
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault);
            when(sourceRepository.findAssetIdsByOrganizationId(organizationId)).thenReturn(List.of());
            when(sourceRepository.findResourceIdsByOrganizationId(organizationId))
                    .thenReturn(List.of(accountId("prodfilessa").toUpperCase(Locale.ROOT)));
            when(sourceRepository.findNamesByOrganizationId(organizationId)).thenReturn(List.of());
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());

            // Act
            BackupVaultDiscoveryResult discovery =
                    service.recordDiscoveredInstances(vaultId, List.of(blobInstance("prodfilessa")), false);

            // Assert
            assertThat(savedSources()).isEmpty();
            assertThat(discovery.resourcesNotInInventory()).isEmpty();
        }

        @Test
        @DisplayName("An asset without a resource name gives its source the asset name")
        void assetWithoutResourceName_namesTheSourceAfterTheAsset() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());
            ComplianceAsset unnamed = ComplianceAsset.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .externalId(accountId("unnamedsa").toLowerCase(Locale.ROOT)).name("Files account")
                    .status(ComplianceAssetStatus.ACTIVE)
                    .resourceType(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT).build();
            when(assetQueryService.getEntitiesByExternalIds(eq(organizationId), anyCollection(),
                    eq(List.of(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT))))
                    .thenReturn(Map.of(unnamed.getExternalId(), unnamed));

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(blobInstance("unnamedsa")), false);

            // Assert
            assertThat(savedSources()).singleElement().satisfies(source -> {
                assertThat(source.getName()).isEqualTo("Files account");
                assertThat(source.getAssetId()).isEqualTo(unnamed.getId());
            });
        }

        @Test
        @DisplayName("Only the storage accounts that are missing are reported, next to the ones that became sources")
        void mixedInstances_reportOnlyTheMissingAccounts() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());

            // Act
            BackupVaultDiscoveryResult discovery = service.recordDiscoveredInstances(vaultId,
                    List.of(blobInstance("prodfilessa"), blobInstance("missing")), false);

            // Assert
            assertThat(savedSources()).singleElement()
                    .satisfies(source -> assertThat(source.getAssetId()).isEqualTo(assetIdOf("prodfilessa")));
            assertThat(discovery.resourcesNotInInventory()).containsExactly(accountId("missing"));
            assertThat(vault.getLastError()).isEqualTo("KAZ_STA_039");
        }

        @Test
        @DisplayName("The vault is locked first, then stamped discovered with an earlier refusal cleared and saved")
        void vault_isLockedThenMarkedDiscoveredAndSaved() {
            // Arrange
            BackupVault vault = followedVault();
            stubFollowedVaultWithNothingFollowed(vault);
            when(sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId))
                    .thenReturn(List.of());

            // Act
            service.recordDiscoveredInstances(vaultId, List.of(), false);

            // Assert
            InOrder order = inOrder(vaultRepository, vaultValidator);
            order.verify(vaultRepository).findByIdForUpdate(vaultId);
            order.verify(vaultValidator).ensureVaultFollowed(vaultId);
            order.verify(vaultRepository).save(vault);
            assertThat(vault.getLastDiscoveredAt()).isEqualTo(NOW);
            assertThat(vault.getLastError()).isNull();
        }

        @Test
        @DisplayName("A vault no longer followed is refused and nothing is added")
        void vaultNoLongerFollowed_addsNothing() {
            // Arrange
            NotFoundException gone = new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_VAULT_FOUND);
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenThrow(gone);

            // Act and Assert
            assertThatThrownBy(() -> service.recordDiscoveredInstances(vaultId, List.of(blobInstance("a")), false))
                    .isSameAs(gone);
            verify(sourceRepository, never()).saveAll(any());
            verify(vaultRepository, never()).save(any(BackupVault.class));
        }
    }

    @Nested
    @DisplayName("Recording a refused discovery")
    class RecordDiscoveryFailed {

        @Test
        @DisplayName("The refusal's error code is stored on the vault, which is locked first")
        void refusal_isStoredOnTheVault() {
            // Arrange
            BackupVault vault = followedVault();
            vault.setLastError(null);
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault);

            // Act
            service.recordDiscoveryFailed(vaultId, "AZR_UPS_006");

            // Assert
            InOrder order = inOrder(vaultRepository);
            order.verify(vaultRepository).findByIdForUpdate(vaultId);
            order.verify(vaultRepository).save(vault);
            assertThat(vault.getLastError()).isEqualTo("AZR_UPS_006");
            assertThat(vault.getLastDiscoveredAt()).isNull();
        }

        @Test
        @DisplayName("A vault no longer followed is refused and nothing is stored")
        void vaultNoLongerFollowed_storesNothing() {
            // Arrange
            NotFoundException gone = new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_VAULT_FOUND);
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenThrow(gone);

            // Act and Assert
            assertThatThrownBy(() -> service.recordDiscoveryFailed(vaultId, "AZR_UPS_006")).isSameAs(gone);
            verify(vaultRepository, never()).save(any(BackupVault.class));
        }
    }
}
