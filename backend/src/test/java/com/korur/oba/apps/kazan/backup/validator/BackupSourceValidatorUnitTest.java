package com.korur.oba.apps.kazan.backup.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class BackupSourceValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();

    @Mock
    private BackupSourceRepository sourceRepository;

    // Answers whether live compliance evidence cites a run of the source.
    @Mock
    private ComplianceEvidenceQueryService evidenceQueryService;

    // Reads the asset a new source names.
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private BackupSourceValidator validator;

    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
        assertThat(((ApplicationException) exception)
                .getErrorCode()).isEqualTo(error.getCode());
    }

    private static final String SERVER_ID = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourcegroups/prod/"
            + "providers/microsoft.dbforpostgresql/flexibleservers/prod-db";

    private ComplianceAsset anAsset(ComplianceAssetStatus status, ComplianceAssetResourceType type) {
        return ComplianceAsset.builder().id(UUID.randomUUID()).organizationId(organizationId).status(status)
                .resourceType(type).externalId(SERVER_ID).build();
    }

    @Nested
    @DisplayName("Ensuring a new source names an asset it may follow")
    class EnsureAssetFollowable {

        @Test
        @DisplayName("An active asset of the organization named by id is returned")
        void activeAssetNamedById_isReturned() {
            // Arrange
            ComplianceAsset asset = anAsset(ComplianceAssetStatus.ACTIVE, ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER);
            BackupSourceRequest request = new BackupSourceRequest(UUID.randomUUID(), asset.getId(), null, null);
            when(assetQueryService.getEntitiesByIds(organizationId, List.of(asset.getId())))
                    .thenReturn(Map.of(asset.getId(), asset));

            // Act
            ComplianceAsset followed = validator.ensureAssetFollowable(organizationId, request,
                    BackupSystem.AZURE_POSTGRESQL_FLEXIBLE);

            // Assert
            assertThat(followed).isSameAs(asset);
        }

        @Test
        @DisplayName("An asset named by the legacy resource id is matched trimmed and lower-cased")
        void activeAssetNamedByLegacyResourceId_isReturned() {
            // Arrange
            ComplianceAsset asset = anAsset(ComplianceAssetStatus.ACTIVE, ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER);
            BackupSourceRequest request = new BackupSourceRequest(UUID.randomUUID(), null,
                    "  " + SERVER_ID.toUpperCase() + " ", null);
            when(assetQueryService.getEntitiesByExternalIds(organizationId, List.of(SERVER_ID),
                    List.of(ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER)))
                    .thenReturn(Map.of(SERVER_ID, asset));

            // Act
            ComplianceAsset followed = validator.ensureAssetFollowable(organizationId, request,
                    BackupSystem.AZURE_POSTGRESQL_FLEXIBLE);

            // Assert
            assertThat(followed).isSameAs(asset);
        }

        @Test
        @DisplayName("A retired asset is refused naming the asset id the client sent")
        void retiredAsset_isRefused() {
            // Arrange
            ComplianceAsset asset = anAsset(ComplianceAssetStatus.RETIRED, ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER);
            BackupSourceRequest request = new BackupSourceRequest(UUID.randomUUID(), asset.getId(), null, null);
            when(assetQueryService.getEntitiesByIds(organizationId, List.of(asset.getId())))
                    .thenReturn(Map.of(asset.getId(), asset));

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureAssetFollowable(organizationId, request,
                    BackupSystem.AZURE_POSTGRESQL_FLEXIBLE))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_BACKUP_SOURCE_ASSET_NOT_FOLLOWABLE);
                        assertThat(exception.getErrorValues()).containsEntry("assetId", asset.getId());
                    });
        }

        @Test
        @DisplayName("An asset of another resource type than the system backs up is refused")
        void assetOfAnotherResourceType_isRefused() {
            // Arrange
            ComplianceAsset asset = anAsset(ComplianceAssetStatus.ACTIVE, ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT);
            BackupSourceRequest request = new BackupSourceRequest(UUID.randomUUID(), asset.getId(), null, null);
            when(assetQueryService.getEntitiesByIds(organizationId, List.of(asset.getId())))
                    .thenReturn(Map.of(asset.getId(), asset));

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureAssetFollowable(organizationId, request,
                    BackupSystem.AZURE_POSTGRESQL_FLEXIBLE))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_BACKUP_SOURCE_ASSET_NOT_FOLLOWABLE));
        }

        @Test
        @DisplayName("An asset of another organization reads as missing and gets the same refusal")
        void assetOfAnotherOrganization_isRefusedLikeAMissingAsset() {
            // Arrange: the organization-scoped read returns nothing for the foreign asset.
            UUID foreignAssetId = UUID.randomUUID();
            BackupSourceRequest request = new BackupSourceRequest(UUID.randomUUID(), foreignAssetId, null, null);
            when(assetQueryService.getEntitiesByIds(organizationId, List.of(foreignAssetId))).thenReturn(Map.of());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureAssetFollowable(organizationId, request,
                    BackupSystem.AZURE_POSTGRESQL_FLEXIBLE))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_BACKUP_SOURCE_ASSET_NOT_FOLLOWABLE);
                        assertThat(exception.getErrorValues()).containsEntry("assetId", foreignAssetId);
                    });
        }

        @Test
        @DisplayName("An unknown legacy resource id is refused naming the resource id the client sent")
        void unknownLegacyResourceId_isRefusedNamingTheResourceId() {
            // Arrange
            BackupSourceRequest request = new BackupSourceRequest(UUID.randomUUID(), null, "/Unknown", null);
            when(assetQueryService.getEntitiesByExternalIds(organizationId, List.of("/unknown"),
                    List.of(ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER))).thenReturn(Map.of());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureAssetFollowable(organizationId, request,
                    BackupSystem.AZURE_POSTGRESQL_FLEXIBLE))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_BACKUP_SOURCE_ASSET_NOT_FOLLOWABLE);
                        assertThat(exception.getErrorValues()).containsEntry("resourceId", "/Unknown");
                    });
        }
    }

    @Nested
    @DisplayName("Ensuring the asset of a source holds a readable Azure resource id")
    class EnsureAssetResourceIdReadable {

        @Test
        @DisplayName("A well-formed id is returned as its parts")
        void wellFormedId_returnsItsParts() {
            // Arrange
            ComplianceAsset asset = anAsset(ComplianceAssetStatus.ACTIVE, ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER);
            BackupSource source = BackupSource.builder().assetId(asset.getId()).build();

            // Act
            AzureResourceId resource = validator.ensureAssetResourceIdReadable(source, asset);

            // Assert
            assertThat(resource.name()).isEqualTo("prod-db");
            assertThat(resource.resourceGroup()).isEqualTo("prod");
            assertThat(resource.subscriptionId()).hasToString("3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d");
        }

        @Test
        @DisplayName("An id that does not parse is refused as a malformed Azure resource id")
        void malformedId_isRefused() {
            // Arrange
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).externalId("not-an-azure-id").build();
            BackupSource source = BackupSource.builder().assetId(asset.getId()).build();

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureAssetResourceIdReadable(source, asset))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorCode())
                            .isEqualTo(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID.getCode()));
        }

        @Test
        @DisplayName("An asset that could not be read is refused like a malformed id")
        void missingAsset_isRefused() {
            // Arrange
            BackupSource source = BackupSource.builder().assetId(UUID.randomUUID()).build();

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureAssetResourceIdReadable(source, null))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    class EnsureSourceExists {

        @Test
        void sourceOfTheOrganization_returnsIt() {
            BackupSource source = BackupSource.builder().name("a").build();
            when(sourceRepository.findByIdAndOrganizationId(sourceId, organizationId)).thenReturn(Optional.of(source));

            assertThat(validator.ensureSourceExists(organizationId, sourceId)).isSameAs(source);
        }

        @Test
        void sourceOfAnotherOrganization_throwsNotFound() {
            when(sourceRepository.findByIdAndOrganizationId(sourceId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureSourceExists(organizationId, sourceId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception, ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND));
        }
    }

    @Nested
    class Uniqueness {

        @Test
        void assetFree_passes() {
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).externalId("/r").build();
            when(sourceRepository.existsByOrganizationIdAndAssetId(organizationId, asset.getId())).thenReturn(false);
            when(sourceRepository.existsByOrganizationIdAndResourceIdIgnoreCase(organizationId, "/r")).thenReturn(false);

            assertThatCode(() -> validator.ensureAssetIsFree(organizationId, asset)).doesNotThrowAnyException();
        }

        @Test
        void assetFollowed_throwsConflict() {
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).externalId("/r").build();
            when(sourceRepository.existsByOrganizationIdAndAssetId(organizationId, asset.getId())).thenReturn(true);

            assertThatThrownBy(() -> validator.ensureAssetIsFree(organizationId, asset))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_BACKUP_SOURCE_RESOURCE_DUPLICATE));
        }

        @Test
        void nameFree_passes() {
            when(sourceRepository.existsByOrganizationIdAndName(organizationId, "a")).thenReturn(false);

            assertThatCode(() -> validator.ensureNameIsUnique(organizationId, "a")).doesNotThrowAnyException();
        }

        @Test
        void nameTaken_throwsConflict() {
            when(sourceRepository.existsByOrganizationIdAndName(organizationId, "a")).thenReturn(true);

            assertThatThrownBy(() -> validator.ensureNameIsUnique(organizationId, "a"))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_BACKUP_SOURCE_NAME_DUPLICATE));
        }
    }

    /**
     * Purpose:
     * Groups the cases of the delete guard on live compliance evidence.
     *
     * Bigger picture:
     * A source delete hides its runs, so the guard decides whether evidence would lose its proof.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureSourceDeletable {

        /**
         * Purpose:
         * Proves that a source whose runs no live evidence cites may be deleted.
         *
         * Bigger picture:
         * Without live evidence nothing loses its proof when the runs are hidden.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void noEvidenceOfItsRuns_passes() {
            when(evidenceQueryService.isBackupSourceInUse(organizationId, sourceId)).thenReturn(false);

            assertThatCode(() -> validator.ensureSourceDeletable(organizationId, sourceId))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Proves that live evidence on a run of the source answers 409 KAZ_STA_027.
         *
         * Bigger picture:
         * The client tells the user to delete or change that evidence first.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void evidenceOfItsRuns_throwsConflict() {
            when(evidenceQueryService.isBackupSourceInUse(organizationId, sourceId)).thenReturn(true);

            assertThatThrownBy(() -> validator.ensureSourceDeletable(organizationId, sourceId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_BACKUP_SOURCE_HAS_EVIDENCE));
        }
    }
}
