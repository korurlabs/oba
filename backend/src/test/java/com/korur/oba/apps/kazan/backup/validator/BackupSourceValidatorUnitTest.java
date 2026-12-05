package com.korur.oba.apps.kazan.backup.validator;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.exception.ExceptionDomainBackupError;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class BackupSourceValidatorUnitTest {

    private static final String SUBSCRIPTION = "3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();

    @Mock
    private BackupSourceRepository sourceRepository;

    @Mock
    private AzureConnectionQueryService connectionQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private BackupSourceValidator validator;

    private static void assertCode(Throwable exception, ExceptionDomainBackupError error) {
        assertThat(((ApplicationException) exception)
                .getErrorCode()).isEqualTo(error.getCode());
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
                    .satisfies(exception -> assertCode(exception, ExceptionDomainBackupError.NOT_BACKUP_SOURCE_FOUND));
        }
    }

    @Nested
    class EnsureConnectionConnected {

        @Test
        void connected_passes() {
            when(connectionQueryService.isConnected(organizationId, connectionId)).thenReturn(true);

            assertThatCode(() -> validator.ensureConnectionConnected(organizationId, connectionId))
                    .doesNotThrowAnyException();
        }

        @Test
        void notConnectedOrOfAnotherOrganization_throwsConflict() {
            when(connectionQueryService.isConnected(organizationId, connectionId)).thenReturn(false);

            assertThatThrownBy(() -> validator.ensureConnectionConnected(organizationId, connectionId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainBackupError.STA_BACKUP_CONNECTION_NOT_CONNECTED));
        }
    }

    @Nested
    class EnsurePostgresFlexibleServer {

        @Test
        void flexibleServerId_returnsItsParts() {
            AzureResourceId resource = validator.ensurePostgresFlexibleServer(organizationId, "/subscriptions/"
                    + SUBSCRIPTION + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/flexibleServers/db1");

            assertThat(resource.subscriptionId()).isEqualTo(UUID.fromString(SUBSCRIPTION));
            assertThat(resource.resourceGroup()).isEqualTo("prod");
            assertThat(resource.name()).isEqualTo("db1");
        }

        @Test
        void providerAndTypeInOtherCase_areAccepted() {
            assertThatCode(() -> validator.ensurePostgresFlexibleServer(organizationId, "/subscriptions/"
                    + SUBSCRIPTION + "/resourceGroups/prod/providers/microsoft.dbforpostgresql/FLEXIBLESERVERS/db1"))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "not-a-resource-id",
                "/subscriptions/" + SUBSCRIPTION + "/resourceGroups/prod/providers/Microsoft.Sql/servers/db1",
                "/subscriptions/" + SUBSCRIPTION + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/servers/db1",
                "/subscriptions/" + SUBSCRIPTION + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/"
                        + "flexibleServers/db1/databases/app",
                "/subscriptions/not-a-uuid/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/flexibleServers/db1"
        })
        void otherResourceOrMalformedId_throwsValidation(String resourceId) {
            assertThatThrownBy(() -> validator.ensurePostgresFlexibleServer(organizationId, resourceId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainBackupError.VAL_BACKUP_SOURCE_RESOURCE_ID_INVALID));
        }
    }

    @Nested
    class EnsureSubscriptionListed {

        private final UUID subscriptionId = UUID.fromString(SUBSCRIPTION);

        @Test
        void listed_passes() {
            when(connectionQueryService.isSubscriptionListed(organizationId, connectionId, subscriptionId))
                    .thenReturn(true);

            assertThatCode(() -> validator.ensureSubscriptionListed(organizationId, connectionId, subscriptionId))
                    .doesNotThrowAnyException();
        }

        @Test
        void notListed_throwsConflict() {
            when(connectionQueryService.isSubscriptionListed(organizationId, connectionId, subscriptionId))
                    .thenReturn(false);

            assertThatThrownBy(() -> validator.ensureSubscriptionListed(organizationId, connectionId, subscriptionId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainBackupError.STA_BACKUP_SUBSCRIPTION_NOT_LISTED));
        }
    }

    @Nested
    class Uniqueness {

        @Test
        void resourceFree_passes() {
            when(sourceRepository.existsByOrganizationIdAndResourceIdIgnoreCase(organizationId, "/r")).thenReturn(false);

            assertThatCode(() -> validator.ensureResourceIsNew(organizationId, "/r")).doesNotThrowAnyException();
        }

        @Test
        void resourceFollowed_throwsConflict() {
            when(sourceRepository.existsByOrganizationIdAndResourceIdIgnoreCase(organizationId, "/r")).thenReturn(true);

            assertThatThrownBy(() -> validator.ensureResourceIsNew(organizationId, "/r"))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainBackupError.STA_BACKUP_SOURCE_RESOURCE_DUPLICATE));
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
                            ExceptionDomainBackupError.STA_BACKUP_SOURCE_NAME_DUPLICATE));
        }
    }
}
