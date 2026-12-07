package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.collector.ComplianceDiscoveryCollector;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryRecordService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ComplianceDiscoverySyncServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-06T05:00:00Z");

    private final ComplianceDiscoveryCollector azure = mock(ComplianceDiscoveryCollector.class);
    private final ComplianceDiscoveryCollector github = mock(ComplianceDiscoveryCollector.class);
    private final ComplianceDiscoveryRecordService recordService = mock(ComplianceDiscoveryRecordService.class);
    private final ComplianceDiscoveryQueryService queryService = mock(ComplianceDiscoveryQueryService.class);
    private final ComplianceDiscoverySyncServiceImpl service = new ComplianceDiscoverySyncServiceImpl(
            List.of(azure, github), recordService, queryService, Clock.fixed(NOW, ZoneOffset.UTC),
            mock(LoggingService.class));

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(azure.source()).thenReturn(ComplianceAssetSource.AZURE);
        when(github.source()).thenReturn(ComplianceAssetSource.GITHUB);
    }

    @Test
    void sync_claimed_collectsThenRecordsWithTheRunStart() {
        ComplianceDiscoveryResult result = new ComplianceDiscoveryResult(ComplianceAssetSource.AZURE, List.of());
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(recordService.claim(organizationId, ComplianceAssetSource.AZURE, NOW)).thenReturn(true);
        when(azure.collect(organizationId)).thenReturn(result);

        boolean ran = service.sync(organizationId, ComplianceAssetSource.AZURE);

        assertThat(ran).isTrue();
        verify(recordService).recordSucceeded(organizationId, result, NOW);
    }

    @Test
    void sync_alreadyRunning_skipsWithoutReading() {
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(recordService.claim(organizationId, ComplianceAssetSource.AZURE, NOW)).thenReturn(false);

        boolean ran = service.sync(organizationId, ComplianceAssetSource.AZURE);

        assertThat(ran).isFalse();
        verify(azure, never()).collect(any());
    }

    @Test
    void sync_providerRefuses_storesTheErrorCodeAndWritesNoFind() {
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(recordService.claim(organizationId, ComplianceAssetSource.AZURE, NOW)).thenReturn(true);
        when(azure.collect(organizationId))
                .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

        service.sync(organizationId, ComplianceAssetSource.AZURE);

        verify(recordService).recordFailed(organizationId, ComplianceAssetSource.AZURE,
                ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED.getCode());
        verify(recordService, never()).recordSucceeded(any(), any(), any());
    }

    @Test
    void sync_unexpectedFailure_releasesTheClaimAndRethrows() {
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(recordService.claim(organizationId, ComplianceAssetSource.AZURE, NOW)).thenReturn(true);
        when(azure.collect(organizationId)).thenThrow(new IllegalStateException("boom"));

        assertThrows(IllegalStateException.class, () -> service.sync(organizationId, ComplianceAssetSource.AZURE));

        verify(recordService).recordFailed(any(), any(), anyString());
    }

    @Test
    @DisplayName("When storing the finds fails, the source is released with the failure stored and the error is rethrown")
    void sync_storingTheFindsFails_releasesTheSourceAndRethrows() {
        // Arrange: the provider answers, but storing its finds fails because a reviewer saved one at the same time.
        ComplianceDiscoveryResult result = new ComplianceDiscoveryResult(ComplianceAssetSource.AZURE, List.of());
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(recordService.claim(organizationId, ComplianceAssetSource.AZURE, NOW)).thenReturn(true);
        when(azure.collect(organizationId)).thenReturn(result);
        ObjectOptimisticLockingFailureException concurrentReview =
                new ObjectOptimisticLockingFailureException(ComplianceAsset.class, UUID.randomUUID());
        doThrow(concurrentReview).when(recordService).recordSucceeded(organizationId, result, NOW);

        // Act: the sync runs.
        ObjectOptimisticLockingFailureException thrown = assertThrows(ObjectOptimisticLockingFailureException.class,
                () -> service.sync(organizationId, ComplianceAssetSource.AZURE));

        // Assert: the caller gets the error, and the source is released with the failure as its last error.
        assertThat(thrown).isSameAs(concurrentReview);
        verify(recordService).recordFailed(organizationId, ComplianceAssetSource.AZURE,
                ComplianceDiscoveryConstant.ERROR_UNEXPECTED);
    }

    @Test
    void sync_unavailable_doesNothing() {
        when(azure.isAvailable(organizationId)).thenReturn(false);

        assertThat(service.sync(organizationId, ComplianceAssetSource.AZURE)).isFalse();

        verify(recordService, never()).claim(any(), any(), any());
    }

    @Test
    void syncNow_everyAvailableSourceRunning_isConflict() {
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(github.isAvailable(organizationId)).thenReturn(true);
        when(recordService.claim(any(), any(), any())).thenReturn(false);

        ConflictException exception = assertThrows(ConflictException.class, () -> service.syncNow(organizationId));

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_DISCOVERY_RUNNING.getCode());
    }

    @Test
    void syncNow_oneSourceRunning_syncsTheOtherAndReturnsTheStates() {
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(github.isAvailable(organizationId)).thenReturn(true);
        when(recordService.claim(organizationId, ComplianceAssetSource.AZURE, NOW)).thenReturn(false);
        when(recordService.claim(organizationId, ComplianceAssetSource.GITHUB, NOW)).thenReturn(true);
        when(github.collect(organizationId))
                .thenReturn(new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, List.of()));
        when(queryService.listSources(organizationId)).thenReturn(List.of());

        service.syncNow(organizationId);

        verify(github).collect(organizationId);
        verify(azure, never()).collect(any());
        verify(queryService).listSources(organizationId);
    }

    @Test
    void syncNow_noSourceAvailable_returnsTheEmptyList() {
        when(queryService.listSources(organizationId)).thenReturn(List.of());

        assertThat(service.syncNow(organizationId)).isEmpty();
    }
}
