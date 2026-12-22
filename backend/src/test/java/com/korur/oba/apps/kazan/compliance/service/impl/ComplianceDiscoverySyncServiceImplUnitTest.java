package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.mockito.InOrder;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDevicePostureService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryRecordService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceDiscoveryValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the discovery sync: a run takes its source before it reads the provider, stores the finds with the run start,
 * stores a refusal as the source's last error, and releases the source on every failure; a manual sync runs every
 * source set up and is refused only when each was already running.
 *
 * Bigger picture:
 * The sync runs unattended every day, so a failure must never leave a source looking busy or finds looking gone.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@DisplayName("Compliance discovery sync")
class ComplianceDiscoverySyncServiceImplUnitTest {

    // The moment every run of these tests starts.
    private static final Instant NOW = Instant.parse("2026-12-06T05:00:00Z");

    // The organization whose sources are synced.
    private final UUID organizationId = UUID.randomUUID();

    // Reads the Azure source.
    private final ComplianceDiscoveryCollector azure = mock(ComplianceDiscoveryCollector.class);

    // Reads the GitHub source.
    private final ComplianceDiscoveryCollector github = mock(ComplianceDiscoveryCollector.class);

    // Takes and releases the source and stores the finds.
    private final ComplianceDiscoveryRecordService recordService = mock(ComplianceDiscoveryRecordService.class);

    // Answers the states of the sources after a manual sync.
    private final ComplianceDiscoveryQueryService queryService = mock(ComplianceDiscoveryQueryService.class);

    // Checks the Macs after a Ulak sync.
    private final ComplianceDevicePostureService devicePostureService = mock(ComplianceDevicePostureService.class);

    // Reads the Ulak source.
    private final ComplianceDiscoveryCollector ulak = mock(ComplianceDiscoveryCollector.class);

    // Records each run.
    private final LoggingService loggingService = mock(LoggingService.class);

    // The stored run states; a source without a row never ran, so it is never in its cooldown.
    private final ComplianceDiscoverySourceRepository sourceRepository =
            mock(ComplianceDiscoverySourceRepository.class);

    // The service under test, with the real validator, so the refusals of a manual sync are the real rules.
    private final ComplianceDiscoverySyncServiceImpl service = new ComplianceDiscoverySyncServiceImpl(
            List.of(azure, github, ulak), recordService, queryService,
            new ComplianceDiscoveryValidator(sourceRepository, Clock.fixed(NOW, ZoneOffset.UTC), loggingService),
            devicePostureService, Clock.fixed(NOW, ZoneOffset.UTC), loggingService);

    /**
     * Purpose:
     * Gives each collector its source.
     *
     * Bigger picture:
     * The service finds the collector of a source by asking each one which source it reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @BeforeEach
    void setUp() {
        when(azure.source()).thenReturn(ComplianceAssetSource.AZURE);
        when(github.source()).thenReturn(ComplianceAssetSource.GITHUB);
        when(ulak.source()).thenReturn(ComplianceAssetSource.ULAK);
    }

    /**
     * Purpose:
     * Sets up Azure as connected for the organization and free for this run.
     *
     * Bigger picture:
     * Most sync tests start from a source this run can take, and vary only what the provider answers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    private void azureIsConnectedAndFree() {
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(recordService.claim(organizationId, ComplianceAssetSource.AZURE, NOW)).thenReturn(true);
    }

    @Nested
    @DisplayName("Syncing one source")
    class Sync {

        @Test
        @DisplayName("A source this run takes is read and its finds are stored with the moment the run started")
        void sourceTaken_storesTheFindsWithTheRunStart() {
            // Arrange
            // Azure is connected and free, and lists nothing new.
            azureIsConnectedAndFree();
            ComplianceDiscoveryResult azureFinds = new ComplianceDiscoveryResult(ComplianceAssetSource.AZURE, List.of());
            when(azure.collect(organizationId)).thenReturn(azureFinds);

            // Act: the Azure source is synced.
            boolean sourceTaken = service.sync(organizationId, ComplianceAssetSource.AZURE);

            // Assert: the run took the source and stored the finds stamped with its start.
            assertThat(sourceTaken).isTrue();
            verify(recordService).recordSucceeded(organizationId, azureFinds, NOW);
            verify(devicePostureService, never()).checkDevices(any());
        }

        @Test
        @DisplayName("A successful Ulak sync checks the organization's Macs after their finds are stored")
        void ulakSyncSucceeds_checksTheMacsAfterStoring() {
            // Arrange
            // Ulak is connected and free, and lists no Mac.
            when(ulak.isAvailable(organizationId)).thenReturn(true);
            when(recordService.claim(organizationId, ComplianceAssetSource.ULAK, NOW)).thenReturn(true);
            ComplianceDiscoveryResult ulakFinds = new ComplianceDiscoveryResult(ComplianceAssetSource.ULAK, List.of());
            when(ulak.collect(organizationId)).thenReturn(ulakFinds);

            // Act: the Ulak source is synced.
            service.sync(organizationId, ComplianceAssetSource.ULAK);

            // Assert: the finds were stored first, then the Macs were checked.
            InOrder storeThenCheck = inOrder(recordService, devicePostureService);
            storeThenCheck.verify(recordService).recordSucceeded(organizationId, ulakFinds, NOW);
            storeThenCheck.verify(devicePostureService).checkDevices(organizationId);
        }

        @Test
        @DisplayName("A Ulak sync the provider refuses checks no Mac")
        void ulakProviderRefuses_checksNoMac() {
            // Arrange
            // Ulak is connected and free, but its read fails with an error code.
            when(ulak.isAvailable(organizationId)).thenReturn(true);
            when(recordService.claim(organizationId, ComplianceAssetSource.ULAK, NOW)).thenReturn(true);
            when(ulak.collect(organizationId))
                    .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

            // Act: the Ulak source is synced.
            service.sync(organizationId, ComplianceAssetSource.ULAK);

            // Assert: no Mac was checked against stale finds.
            verify(devicePostureService, never()).checkDevices(any());
        }

        @Test
        @DisplayName("A source another run holds is skipped without reading the provider")
        void sourceHeldByAnotherRun_skipsWithoutReading() {
            // Arrange
            // Azure is connected, but another run holds it.
            when(azure.isAvailable(organizationId)).thenReturn(true);
            when(recordService.claim(organizationId, ComplianceAssetSource.AZURE, NOW)).thenReturn(false);

            // Act: the Azure source is synced.
            boolean sourceTaken = service.sync(organizationId, ComplianceAssetSource.AZURE);

            // Assert: the run did not take the source and never asked the provider.
            assertThat(sourceTaken).isFalse();
            verify(azure, never()).collect(any());
        }

        @Test
        @DisplayName("A provider refusal is stored as the source's last error and no find is written")
        void providerRefuses_storesTheErrorCodeAndWritesNoFind() {
            // Arrange
            // Azure is connected and free, but refuses the credentials.
            azureIsConnectedAndFree();
            when(azure.collect(organizationId))
                    .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

            // Act: the Azure source is synced.
            service.sync(organizationId, ComplianceAssetSource.AZURE);

            // Assert: the refusal's code is the source's last error, and the finds stay as they were.
            verify(recordService).recordFailed(organizationId, ComplianceAssetSource.AZURE,
                    ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED.getCode());
            verify(recordService, never()).recordSucceeded(any(), any(), any());
        }

        @Test
        @DisplayName("An unexpected provider failure releases the source as unexpected and reaches the caller")
        void providerFailsUnexpectedly_releasesTheSourceAndRethrows() {
            // Arrange
            // Azure is connected and free, but its read fails with an error that carries no code.
            azureIsConnectedAndFree();
            when(azure.collect(organizationId)).thenThrow(new IllegalStateException("boom"));

            // Act: the Azure source is synced.
            assertThrows(IllegalStateException.class, () -> service.sync(organizationId, ComplianceAssetSource.AZURE));

            // Assert: the source is released with the unexpected error, so the next run is not blocked.
            verify(recordService).recordFailed(organizationId, ComplianceAssetSource.AZURE,
                    ComplianceDiscoveryConstant.ERROR_UNEXPECTED);
        }

        @Test
        @DisplayName("When storing the finds fails, the source is released with the failure stored and the error is "
                + "rethrown")
        void storingTheFindsFails_releasesTheSourceAndRethrows() {
            // Arrange
            // The provider answers, but storing its finds fails because a reviewer saved one at the same time.
            azureIsConnectedAndFree();
            ComplianceDiscoveryResult azureFinds = new ComplianceDiscoveryResult(ComplianceAssetSource.AZURE, List.of());
            when(azure.collect(organizationId)).thenReturn(azureFinds);
            ObjectOptimisticLockingFailureException concurrentReview =
                    new ObjectOptimisticLockingFailureException(ComplianceAsset.class, UUID.randomUUID());
            doThrow(concurrentReview).when(recordService).recordSucceeded(organizationId, azureFinds, NOW);

            // Act: the sync runs.
            ObjectOptimisticLockingFailureException thrown = assertThrows(
                    ObjectOptimisticLockingFailureException.class,
                    () -> service.sync(organizationId, ComplianceAssetSource.AZURE));

            // Assert: the caller gets the error, and the source is released with the failure as its last error.
            assertThat(thrown).isSameAs(concurrentReview);
            verify(recordService).recordFailed(organizationId, ComplianceAssetSource.AZURE,
                    ComplianceDiscoveryConstant.ERROR_UNEXPECTED);
        }

        @Test
        @DisplayName("A source the organization has not connected is not taken")
        void sourceNotConnected_doesNothing() {
            // Arrange: the organization has not connected Azure.
            when(azure.isAvailable(organizationId)).thenReturn(false);

            // Act: the Azure source is synced.
            boolean sourceTaken = service.sync(organizationId, ComplianceAssetSource.AZURE);

            // Assert: the run did nothing and never asked to hold the source.
            assertThat(sourceTaken).isFalse();
            verify(recordService, never()).claim(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("Syncing every source now")
    class SyncNow {

        @Test
        @DisplayName("When every connected source is already running, the manual sync is refused as running")
        void everyConnectedSourceRunning_isRefusedAsRunning() {
            // Arrange
            // Both sources are connected, and other runs hold both.
            when(azure.isAvailable(organizationId)).thenReturn(true);
            when(github.isAvailable(organizationId)).thenReturn(true);
            when(recordService.claim(any(), any(), any())).thenReturn(false);

            // Act: the admin asks for a sync now.
            ConflictException refusal = assertThrows(ConflictException.class, () -> service.syncNow(organizationId));

            // Assert: the admin is told a sync is already running.
            assertThat(refusal.getErrorCode())
                    .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_DISCOVERY_RUNNING.getCode());
        }

        @Test
        @DisplayName("When every connected source ran a minute ago, the manual sync is refused before any read")
        void everyConnectedSourceRanRecently_isRefusedBeforeAnyRead() {
            // Arrange
            // Both sources are connected, and both finished a run one minute ago.
            when(azure.isAvailable(organizationId)).thenReturn(true);
            when(github.isAvailable(organizationId)).thenReturn(true);
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(
                    aStateThatRanAt(ComplianceAssetSource.AZURE, NOW.minusSeconds(60)),
                    aStateThatRanAt(ComplianceAssetSource.GITHUB, NOW.minusSeconds(60))));

            // Act: the admin asks for a sync now.
            // Assert: the admin is told to wait.
            assertThrows(TooManyRequestsException.class, () -> service.syncNow(organizationId));

            // Assert: no source was taken and no provider was read.
            verify(recordService, never()).claim(any(), any(), any());
            verify(azure, never()).collect(any());
            verify(github, never()).collect(any());
        }

        @Test
        @DisplayName("When one source is running, the other is synced and the states of both are answered")
        void oneSourceRunning_syncsTheOtherAndAnswersTheStates() {
            // Arrange
            // Both sources are connected; another run holds Azure, GitHub is free and lists nothing new.
            when(azure.isAvailable(organizationId)).thenReturn(true);
            when(github.isAvailable(organizationId)).thenReturn(true);
            when(recordService.claim(organizationId, ComplianceAssetSource.AZURE, NOW)).thenReturn(false);
            when(recordService.claim(organizationId, ComplianceAssetSource.GITHUB, NOW)).thenReturn(true);
            when(github.collect(organizationId))
                    .thenReturn(new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, List.of()));
            when(queryService.listSources(organizationId)).thenReturn(List.of());

            // Act: the admin asks for a sync now.
            service.syncNow(organizationId);

            // Assert: only GitHub was read, and the states were read after the run.
            verify(github).collect(organizationId);
            verify(azure, never()).collect(any());
            verify(queryService).listSources(organizationId);
        }

        @Test
        @DisplayName("An organization without a connected source gets an empty list, not a refusal")
        void noSourceConnected_answersTheEmptyList() {
            // Arrange: no source is connected, so there are no states.
            when(queryService.listSources(organizationId)).thenReturn(List.of());

            // Act: the admin asks for a sync now.
            List<ComplianceDiscoverySourceResponse> sourceStates = service.syncNow(organizationId);

            // Assert: the answer is empty.
            assertThat(sourceStates).isEmpty();
        }
    }

    /**
     * Purpose:
     * A stored run state of a source of the organization that finished its last run at the given moment.
     *
     * Bigger picture:
     * The cooldown of a manual sync counts from the last run of each source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param source    the source
     * @param lastRunAt when its last run finished
     * @return the stored state
     */
    private ComplianceDiscoverySource aStateThatRanAt(ComplianceAssetSource source, Instant lastRunAt) {
        return ComplianceDiscoverySource.builder().organizationId(organizationId).source(source)
                .lastRunAt(lastRunAt).build();
    }
}
