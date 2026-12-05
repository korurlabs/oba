package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.mockito.InOrder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.service.BackupSourceSyncServiceLogConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapperImpl;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceService;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerBackupsPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class BackupSourceSyncServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();
    private final UUID subscriptionId = UUID.randomUUID();

    @Mock
    private BackupSourceRepository sourceRepository;

    @Mock
    private BackupSourceService sourceService;

    @Mock
    private BackupSourceQueryService sourceQueryService;

    @Mock
    private BackupSourceValidator sourceValidator;

    @Mock
    private AzureResourceManagerQueryService resourceManagerQueryService;

    @Mock
    private LoggingService loggingService;

    private BackupSourceSyncServiceImpl service;

    private AzureResourceId server;

    @BeforeEach
    void setUp() {
        service = new BackupSourceSyncServiceImpl(sourceRepository, sourceService, sourceQueryService,
                sourceValidator, new BackupSourceMapperImpl(), resourceManagerQueryService, loggingService);
        server = new AzureResourceId(subscriptionId, "prod", "Microsoft.DBforPostgreSQL", "flexibleServers",
                "prod-db", null);
    }

    private void sourceExists() {
        BackupSource source = BackupSource.builder()
                .organizationId(organizationId)
                .connectionId(connectionId)
                .system(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE)
                .subscriptionId(subscriptionId)
                .resourceGroup("prod")
                .serverName("prod-db")
                .build();
        source.setId(sourceId);
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
    }

    @Test
    void syncSource_azureAnswers_recordsServerAndBackups() {
        sourceExists();
        AzurePostgresServerPayload serverPayload = new AzurePostgresServerPayload(7, false, null);
        List<AzurePostgresBackupPayload> backups = List.of(
                new AzurePostgresBackupPayload("b1", "Full", Instant.parse("2026-12-05T03:00:00Z")));
        when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId, server))
                .thenReturn(new AzurePostgresServerBackupsPayload(serverPayload, backups));

        service.syncSource(sourceId);

        verify(resourceManagerQueryService).getPostgresFlexibleServerWithBackups(organizationId, connectionId, server);
        verify(sourceService).recordSyncSucceeded(sourceId, serverPayload, backups);
        verify(sourceService, never()).recordSyncFailed(any(), anyString());
    }

    @Test
    void syncSource_azureRefusesServer_recordsFailingWithItsCode() {
        sourceExists();
        when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId, server))
                .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

        service.syncSource(sourceId);

        verify(sourceService).recordSyncFailed(sourceId,
                ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED.getCode());
        verify(sourceService, never()).recordSyncSucceeded(any(), any(), any());
    }

    @Test
    void syncSource_tokenExchangeRefusedWithAadstsCode_recordsCodeWithTheDetail() {
        sourceExists();
        when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId, server))
                .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_TOKEN_EXCHANGE_REFUSED,
                        Map.of(AzureResourceManagerConstant.FIELD_AADSTS_CODE, "AADSTS700213")));

        service.syncSource(sourceId);

        verify(sourceService).recordSyncFailed(sourceId, "AZR_UPS_009:AADSTS700213");
    }

    @Test
    void syncSource_connectionNoLongerConnected_recordsFailingWithItsCode() {
        sourceExists();
        when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId, server))
                .thenThrow(new ConflictException(ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED));

        service.syncSource(sourceId);

        verify(sourceService).recordSyncFailed(sourceId,
                ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED.getCode());
        verify(sourceService, never()).recordSyncSucceeded(any(), any(), any());
    }

    @Test
    void syncSource_sourceGone_callsNothing() {
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.empty());

        service.syncSource(sourceId);

        verifyNoInteractions(resourceManagerQueryService, sourceService);
    }

    @Test
    void syncSourceNow_sourceOfAnotherOrganization_throwsNotFoundAndCallsNoAzure() {
        when(sourceValidator.ensureSourceExists(organizationId, sourceId))
                .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND));

        assertThatThrownBy(() -> service.syncSourceNow(organizationId, sourceId))
                .isInstanceOf(NotFoundException.class);
        verifyNoInteractions(resourceManagerQueryService, sourceService);
    }

    @Test
    void syncSourceNow_azureRefuses_stillReturnsTheStoredSource() {
        sourceExists();
        when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId, server))
                .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_UNREACHABLE));
        BackupSourceResponse stored = new BackupSourceMapperImpl().toResponse(BackupSource.builder().build(), null);
        when(sourceQueryService.getSource(organizationId, sourceId)).thenReturn(stored);

        assertThat(service.syncSourceNow(organizationId, sourceId)).isSameAs(stored);
        verify(sourceService).recordSyncFailed(sourceId, ExceptionDomainAzureError.UPS_AZURE_ARM_UNREACHABLE.getCode());
    }

    @Test
    void createAndSyncSource_createsThenSyncsThenReadsTheSource() {
        User user = User.builder().build();
        BackupSourceRequest request = new BackupSourceRequest(connectionId, "/subscriptions/x", null);
        when(sourceService.createSource(user, organizationId, request)).thenReturn(sourceId);
        sourceExists();
        when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId, server))
                .thenReturn(new AzurePostgresServerBackupsPayload(new AzurePostgresServerPayload(7, false, null),
                        List.of()));

        service.createAndSyncSource(user, organizationId, request);

        InOrder order = inOrder(sourceService, resourceManagerQueryService, sourceQueryService);
        order.verify(sourceService).createSource(user, organizationId, request);
        order.verify(resourceManagerQueryService)
                .getPostgresFlexibleServerWithBackups(organizationId, connectionId, server);
        order.verify(sourceService).recordSyncSucceeded(eq(sourceId), any(), eq(List.of()));
        order.verify(sourceQueryService).getSource(organizationId, sourceId);
    }

    @Test
    void createAndSyncSource_firstSyncFailsUnexpectedly_stillReturnsTheSavedSource() {
        User user = User.builder().build();
        BackupSourceRequest request = new BackupSourceRequest(connectionId, "/subscriptions/x", null);
        when(sourceService.createSource(user, organizationId, request)).thenReturn(sourceId);
        sourceExists();
        AzurePostgresServerPayload serverPayload = new AzurePostgresServerPayload(7, false, null);
        when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId, server))
                .thenReturn(new AzurePostgresServerBackupsPayload(serverPayload, List.of()));
        DataAccessResourceFailureException failure = new DataAccessResourceFailureException("database down");
        doThrow(failure).when(sourceService).recordSyncSucceeded(sourceId, serverPayload, List.of());
        BackupSourceResponse pending = new BackupSourceMapperImpl().toResponse(BackupSource.builder().build(), null);
        when(sourceQueryService.getSource(organizationId, sourceId)).thenReturn(pending);

        assertThat(service.createAndSyncSource(user, organizationId, request)).isSameAs(pending);
        verify(loggingService).error(any(), any(), eq(BackupSourceSyncServiceLogConstant.FIRST_SYNC_FAILED),
                eq(failure), eq(sourceId), eq(organizationId));
    }
}
