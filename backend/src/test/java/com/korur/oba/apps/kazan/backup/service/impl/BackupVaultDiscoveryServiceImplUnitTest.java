package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultDiscoveryResult;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowResult;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowed;
import com.korur.oba.apps.kazan.backup.dto.request.BackupVaultCreateRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceContainerMapperImpl;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapperImpl;
import com.korur.oba.apps.kazan.backup.mapper.BackupVaultMapperImpl;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceSyncService;
import com.korur.oba.apps.kazan.backup.service.BackupVaultService;
import com.korur.oba.apps.kazan.backup.validator.BackupVaultValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins how a vault is followed and discovered: the checks before anything is stored, the sources added and checked at
 * once, the concurrent add that lost a race, and the hourly discovery that stores an Azure refusal on the vault.
 *
 * Bigger picture:
 * Adding a vault must never leave a half-followed vault because Azure refused, and the hourly job must never throw
 * Azure's refusal, because one refused vault must not stop the others from being discovered.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Backup vault discovery")
class BackupVaultDiscoveryServiceImplUnitTest {

    private static final UUID SUBSCRIPTION_ID = UUID.randomUUID();

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID vaultId = UUID.randomUUID();

    private final AzureResourceId vaultResource = new AzureResourceId(SUBSCRIPTION_ID, "backup",
            "Microsoft.DataProtection", "backupVaults", "prod-backups", null);

    @Mock
    private BackupVaultService vaultService;

    @Mock
    private BackupSourceSyncService sourceSyncService;

    @Mock
    private BackupSourceRepository sourceRepository;

    @Mock
    private BackupVaultValidator vaultValidator;

    @Mock
    private AzureConnectionQueryService connectionQueryService;

    @Mock
    private AzureResourceManagerQueryService resourceManagerQueryService;

    @Mock
    private LoggingService loggingService;

    private BackupVaultDiscoveryServiceImpl service;

    @BeforeEach
    void setUp() {
        BackupSourceMapperImpl sourceMapper = new BackupSourceMapperImpl(new BackupSourceContainerMapperImpl());
        service = new BackupVaultDiscoveryServiceImpl(vaultService, sourceSyncService, sourceRepository,
                new BackupVaultMapperImpl(sourceMapper), vaultValidator, connectionQueryService,
                resourceManagerQueryService, loggingService);
    }

    private BackupVault vault() {
        BackupVault vault = BackupVault.builder().organizationId(organizationId).connectionId(connectionId)
                .resourceId("/vault").subscriptionId(SUBSCRIPTION_ID).resourceGroup("backup").name("prod-backups")
                .build();
        vault.setId(vaultId);
        return vault;
    }

    private BackupSource source(UUID id, String name) {
        BackupSource source = BackupSource.builder().name(name).resourceName(name).build();
        source.setId(id);
        return source;
    }

    private static AzureBackupInstancePayload instance() {
        return new AzureBackupInstancePayload("/instances/a", "a",
                AzureResourceManagerConstant.STORAGE_BLOB_DATASOURCE_TYPE, "/account", "a", "/policy", true,
                List.of(), true, List.of());
    }

    private static BackupVaultDiscoveryResult added(UUID... sourcesAdded) {
        return new BackupVaultDiscoveryResult(List.of(sourcesAdded), List.of());
    }

    @Nested
    @DisplayName("Following a vault")
    class FollowVault {

        private final User user = User.builder().build();

        private final BackupVaultCreateRequest request = new BackupVaultCreateRequest(connectionId, "  /vault ");

        @Test
        @DisplayName("A new vault is read, followed, its sources added and checked at once, and answered with them")
        void newVault_isFollowedWithItsSourcesCheckedAtOnce() {
            // Arrange
            UUID firstId = UUID.randomUUID();
            UUID secondId = UUID.randomUUID();
            List<AzureBackupInstancePayload> instances = List.of(instance());
            when(connectionQueryService.getReadableBackupVault(organizationId, connectionId, "/vault"))
                    .thenReturn(vaultResource);
            when(resourceManagerQueryService.listBackupInstances(organizationId, connectionId, vaultResource))
                    .thenReturn(instances);
            when(vaultService.recordVaultFollowed(user, organizationId, connectionId, vaultResource, "/vault"))
                    .thenReturn(new BackupVaultFollowed(vaultId, true));
            when(vaultService.recordDiscoveredInstances(vaultId, instances, true))
                    .thenReturn(added(firstId, secondId));
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault());
            when(sourceRepository.findAllById(List.of(firstId, secondId)))
                    .thenReturn(List.of(source(secondId, "second"), source(firstId, "first")));

            // Act
            BackupVaultFollowResult result = service.followVault(user, organizationId, request);

            // Assert
            assertThat(result.followedNow()).isTrue();
            assertThat(result.vault().id()).isEqualTo(vaultId);
            assertThat(result.vault().name()).isEqualTo("prod-backups");
            assertThat(result.vault().sources()).extracting(source -> source.name())
                    .containsExactly("first", "second");
            InOrder order = inOrder(connectionQueryService, resourceManagerQueryService, vaultService,
                    sourceSyncService);
            order.verify(connectionQueryService).getReadableBackupVault(organizationId, connectionId, "/vault");
            order.verify(resourceManagerQueryService).listBackupInstances(organizationId, connectionId,
                    vaultResource);
            order.verify(vaultService).recordVaultFollowed(user, organizationId, connectionId, vaultResource,
                    "/vault");
            order.verify(vaultService).recordDiscoveredInstances(vaultId, instances, true);
            order.verify(sourceSyncService).syncSource(firstId);
            order.verify(sourceSyncService).syncSource(secondId);
        }

        @Test
        @DisplayName("A vault already followed is answered as not followed now")
        void vaultAlreadyFollowed_isAnsweredAsNotFollowedNow() {
            // Arrange
            when(connectionQueryService.getReadableBackupVault(organizationId, connectionId, "/vault"))
                    .thenReturn(vaultResource);
            when(resourceManagerQueryService.listBackupInstances(organizationId, connectionId, vaultResource))
                    .thenReturn(List.of());
            when(vaultService.recordVaultFollowed(user, organizationId, connectionId, vaultResource, "/vault"))
                    .thenReturn(new BackupVaultFollowed(vaultId, false));
            when(vaultService.recordDiscoveredInstances(vaultId, List.of(), true)).thenReturn(added());
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault());
            when(sourceRepository.findAllById(List.of())).thenReturn(List.of());

            // Act
            BackupVaultFollowResult result = service.followVault(user, organizationId, request);

            // Assert
            assertThat(result.followedNow()).isFalse();
            assertThat(result.vault().sources()).isEmpty();
            verify(sourceSyncService, never()).syncSource(any());
        }

        @Test
        @DisplayName("A refused connection or vault id goes up and nothing is read or stored")
        void vaultRefused_goesUpAndStoresNothing() {
            // Arrange
            NotFoundException notFound = new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_BACKUP_VAULT_FOUND);
            when(connectionQueryService.getReadableBackupVault(organizationId, connectionId, "/vault"))
                    .thenThrow(notFound);

            // Act and Assert
            assertThatThrownBy(() -> service.followVault(user, organizationId, request)).isSameAs(notFound);
            verify(resourceManagerQueryService, never()).listBackupInstances(any(), any(), any());
            verify(vaultService, never()).recordVaultFollowed(any(), any(), any(), any(), anyString());
        }

        @Test
        @DisplayName("Azure refusing the read of the instances goes up before the vault is followed")
        void instancesRefused_goesUpBeforeTheVaultIsFollowed() {
            // Arrange
            BadGatewayException refusal = new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_UNREACHABLE);
            when(connectionQueryService.getReadableBackupVault(organizationId, connectionId, "/vault"))
                    .thenReturn(vaultResource);
            when(resourceManagerQueryService.listBackupInstances(organizationId, connectionId, vaultResource))
                    .thenThrow(refusal);

            // Act and Assert
            assertThatThrownBy(() -> service.followVault(user, organizationId, request)).isSameAs(refusal);
            verify(vaultService, never()).recordVaultFollowed(any(), any(), any(), any(), anyString());
        }

        @Test
        @DisplayName("A concurrent add of the same vault is read back by a second call")
        void concurrentFollowOfTheSameVault_isReadBack() {
            // Arrange
            when(connectionQueryService.getReadableBackupVault(organizationId, connectionId, "/vault"))
                    .thenReturn(vaultResource);
            when(resourceManagerQueryService.listBackupInstances(organizationId, connectionId, vaultResource))
                    .thenReturn(List.of());
            when(vaultService.recordVaultFollowed(user, organizationId, connectionId, vaultResource, "/vault"))
                    .thenThrow(new DataIntegrityViolationException("duplicate"))
                    .thenReturn(new BackupVaultFollowed(vaultId, false));
            when(vaultService.recordDiscoveredInstances(vaultId, List.of(), true)).thenReturn(added());
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault());
            when(sourceRepository.findAllById(List.of())).thenReturn(List.of());

            // Act
            BackupVaultFollowResult result = service.followVault(user, organizationId, request);

            // Assert
            assertThat(result.followedNow()).isFalse();
            verify(vaultService, times(2)).recordVaultFollowed(user, organizationId, connectionId, vaultResource,
                    "/vault");
        }

        @Test
        @DisplayName("A concurrent discovery that added a source first makes the second call skip it")
        void concurrentDiscovery_isRetriedOnce() {
            // Arrange
            List<AzureBackupInstancePayload> instances = List.of(instance());
            when(connectionQueryService.getReadableBackupVault(organizationId, connectionId, "/vault"))
                    .thenReturn(vaultResource);
            when(resourceManagerQueryService.listBackupInstances(organizationId, connectionId, vaultResource))
                    .thenReturn(instances);
            when(vaultService.recordVaultFollowed(user, organizationId, connectionId, vaultResource, "/vault"))
                    .thenReturn(new BackupVaultFollowed(vaultId, true));
            when(vaultService.recordDiscoveredInstances(vaultId, instances, true))
                    .thenThrow(new DataIntegrityViolationException("duplicate"))
                    .thenReturn(added());
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault());
            when(sourceRepository.findAllById(List.of())).thenReturn(List.of());

            // Act
            BackupVaultFollowResult result = service.followVault(user, organizationId, request);

            // Assert
            assertThat(result.vault().sources()).isEmpty();
            verify(vaultService, times(2)).recordDiscoveredInstances(vaultId, instances, true);
        }

        @Test
        @DisplayName("A first check that fails leaves the source for the hourly check and the others are still checked")
        void firstCheckFails_theOthersAreStillChecked() {
            // Arrange
            UUID failingId = UUID.randomUUID();
            UUID okId = UUID.randomUUID();
            List<AzureBackupInstancePayload> instances = List.of(instance());
            when(connectionQueryService.getReadableBackupVault(organizationId, connectionId, "/vault"))
                    .thenReturn(vaultResource);
            when(resourceManagerQueryService.listBackupInstances(organizationId, connectionId, vaultResource))
                    .thenReturn(instances);
            when(vaultService.recordVaultFollowed(user, organizationId, connectionId, vaultResource, "/vault"))
                    .thenReturn(new BackupVaultFollowed(vaultId, true));
            when(vaultService.recordDiscoveredInstances(vaultId, instances, true))
                    .thenReturn(added(failingId, okId));
            doThrow(new IllegalStateException("database down")).when(sourceSyncService).syncSource(failingId);
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault());
            when(sourceRepository.findAllById(List.of(failingId, okId)))
                    .thenReturn(List.of(source(failingId, "failing"), source(okId, "ok")));

            // Act
            BackupVaultFollowResult result = service.followVault(user, organizationId, request);

            // Assert
            verify(sourceSyncService).syncSource(okId);
            assertThat(result.vault().sources()).hasSize(2);
        }

        @Test
        @DisplayName("A source removed before the answer is not named in it")
        void sourceRemovedMeanwhile_isNotNamed() {
            // Arrange
            UUID keptId = UUID.randomUUID();
            UUID removedId = UUID.randomUUID();
            List<AzureBackupInstancePayload> instances = List.of(instance());
            when(connectionQueryService.getReadableBackupVault(organizationId, connectionId, "/vault"))
                    .thenReturn(vaultResource);
            when(resourceManagerQueryService.listBackupInstances(organizationId, connectionId, vaultResource))
                    .thenReturn(instances);
            when(vaultService.recordVaultFollowed(user, organizationId, connectionId, vaultResource, "/vault"))
                    .thenReturn(new BackupVaultFollowed(vaultId, true));
            when(vaultService.recordDiscoveredInstances(vaultId, instances, true))
                    .thenReturn(added(keptId, removedId));
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault());
            when(sourceRepository.findAllById(List.of(keptId, removedId))).thenReturn(List.of(source(keptId, "kept")));

            // Act
            BackupVaultFollowResult result = service.followVault(user, organizationId, request);

            // Assert
            assertThat(result.vault().sources()).extracting(source -> source.name()).containsExactly("kept");
        }
    }

    @Nested
    @DisplayName("Discovering a vault")
    class DiscoverVault {

        @Test
        @DisplayName("The hourly discovery adds the new instances without bringing removed ones back")
        void followedVault_recordsInstancesWithoutIncludeRemoved() {
            // Arrange
            BackupVault vault = vault();
            List<AzureBackupInstancePayload> instances = List.of(instance());
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault);
            when(resourceManagerQueryService.listBackupInstances(organizationId, connectionId, vaultResource))
                    .thenReturn(instances);
            when(vaultService.recordDiscoveredInstances(vaultId, instances, false))
                    .thenReturn(added(UUID.randomUUID()));

            // Act
            service.discoverVault(vaultId);

            // Assert
            verify(vaultService).recordDiscoveredInstances(vaultId, instances, false);
            verify(vaultService, never()).recordDiscoveryFailed(any(), anyString());
        }

        @Test
        @DisplayName("An Azure refusal is stored on the vault with its code and is never thrown")
        void azureRefuses_isStoredOnTheVaultAndNotThrown() {
            // Arrange
            BackupVault vault = vault();
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenReturn(vault);
            when(resourceManagerQueryService.listBackupInstances(organizationId, connectionId, vaultResource))
                    .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

            // Act
            service.discoverVault(vaultId);

            // Assert
            verify(vaultService).recordDiscoveryFailed(vaultId,
                    ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED.getCode());
            verify(vaultService, never()).recordDiscoveredInstances(any(), any(), anyBoolean());
        }

        @Test
        @DisplayName("A vault that is no longer followed is refused and Azure is not read")
        void vaultNoLongerFollowed_isRefused() {
            // Arrange
            NotFoundException gone = new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_VAULT_FOUND);
            when(vaultValidator.ensureVaultFollowed(vaultId)).thenThrow(gone);

            // Act and Assert
            assertThatThrownBy(() -> service.discoverVault(vaultId)).isSameAs(gone);
            verify(resourceManagerQueryService, never()).listBackupInstances(any(), any(), any());
            verify(vaultService, never()).recordDiscoveredInstances(eq(vaultId), any(), anyBoolean());
        }
    }
}
