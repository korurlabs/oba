package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the rules of a manual discovery sync: it is refused while every source to run is in its cooldown, and when
 * sources are set up and none of them ran.
 *
 * Bigger picture:
 * A refusal tells the admin to wait, for the cooldown or for the sync that holds the sources; an organization without
 * sources must see neither refusal, since there is nothing to wait for.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
@DisplayName("Compliance discovery rules")
class ComplianceDiscoveryValidatorUnitTest {

    // The organization of the manual sync.
    private final UUID organizationId = UUID.randomUUID();

    // The moment of every check.
    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    // The stored run states of the organization.
    private final ComplianceDiscoverySourceRepository sourceRepository =
            mock(ComplianceDiscoverySourceRepository.class);

    // The validator under test, with a fixed clock and a mocked log.
    private final ComplianceDiscoveryValidator validator = new ComplianceDiscoveryValidator(sourceRepository,
            Clock.fixed(NOW, ZoneOffset.UTC), mock(LoggingService.class));

    /**
     * Purpose:
     * A stored run state of a source of the organization that finished its last run at the given moment.
     *
     * Bigger picture:
     * The cooldown counts from the last run of each source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param source    the source
     * @param lastRunAt when its last run finished, or null when it never finished one
     * @return the stored state
     */
    private ComplianceDiscoverySource aStateThatRanAt(ComplianceAssetSource source, Instant lastRunAt) {
        return ComplianceDiscoverySource.builder().organizationId(organizationId).source(source)
                .lastRunAt(lastRunAt).build();
    }

    @Nested
    @DisplayName("Checking the cooldown of a manual sync")
    class EnsureCooldownPassed {

        @Test
        @DisplayName("Every source ran recently: refused with 429 and the shortest wait, rounded up to seconds")
        void everySourceRanRecently_isRefusedWithTheShortestWait() {
            // Arrange
            // Azure finished 60.5 s ago and GitHub 240.5 s ago, so GitHub leaves its cooldown first, in 59.5 s.
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(
                    aStateThatRanAt(ComplianceAssetSource.AZURE, NOW.minusMillis(60_500)),
                    aStateThatRanAt(ComplianceAssetSource.GITHUB, NOW.minusSeconds(240).minusMillis(500))));

            // Act: the cooldown of a sync of both sources is checked.
            TooManyRequestsException refusal = assertThrows(TooManyRequestsException.class,
                    () -> validator.ensureCooldownPassed(organizationId,
                            List.of(ComplianceAssetSource.AZURE, ComplianceAssetSource.GITHUB)));

            // Assert: the admin is told to wait 60 whole seconds, in the body and in the header.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionApiError.TOO_MANY_REQUESTS.getCode());
            assertThat(refusal.getErrorValues())
                    .containsEntry(ComplianceDiscoveryConstant.FIELD_RETRY_AFTER, 60L);
            assertThat(refusal.getRetryAfter()).isEqualTo(Duration.ofSeconds(60));
        }

        @Test
        @DisplayName("One source left its cooldown: passes")
        void oneSourceCooledDown_passes() {
            // Arrange: Azure ran a minute ago, GitHub exactly five minutes ago.
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(
                    aStateThatRanAt(ComplianceAssetSource.AZURE, NOW.minusSeconds(60)),
                    aStateThatRanAt(ComplianceAssetSource.GITHUB,
                            NOW.minus(ComplianceDiscoveryConstant.MANUAL_SYNC_COOLDOWN))));

            // Act and Assert: the sync may start.
            assertThatCode(() -> validator.ensureCooldownPassed(organizationId,
                    List.of(ComplianceAssetSource.AZURE, ComplianceAssetSource.GITHUB)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A source that never finished a run: passes")
        void aSourceNeverRan_passes() {
            // Arrange: Azure ran a minute ago; GitHub has a row from a claim but never finished a run.
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(
                    aStateThatRanAt(ComplianceAssetSource.AZURE, NOW.minusSeconds(60)),
                    aStateThatRanAt(ComplianceAssetSource.GITHUB, null)));

            // Act and Assert: the sync may start.
            assertThatCode(() -> validator.ensureCooldownPassed(organizationId,
                    List.of(ComplianceAssetSource.AZURE, ComplianceAssetSource.GITHUB)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A recent run of a source the sync would not run does not count: passes")
        void onlyASourceNotToRunRanRecently_passes() {
            // Arrange: GitHub ran a minute ago, but only Azure is set up and Azure never ran.
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(
                    aStateThatRanAt(ComplianceAssetSource.GITHUB, NOW.minusSeconds(60))));

            // Act and Assert: the sync may start.
            assertThatCode(() -> validator.ensureCooldownPassed(organizationId, List.of(ComplianceAssetSource.AZURE)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("No source set up: passes without reading the states")
        void noSourceToRun_passesWithoutReading() {
            // Act and Assert: the sync of nothing may start.
            assertThatCode(() -> validator.ensureCooldownPassed(organizationId, List.of()))
                    .doesNotThrowAnyException();

            // Assert: the stored states were not read.
            verify(sourceRepository, never()).findByOrganizationId(organizationId);
        }
    }

    @Nested
    @DisplayName("Checking that a manual sync ran a source")
    class EnsureASourceRan {

        @ParameterizedTest(name = "{0} set up, {1} ran")
        @CsvSource({"2, 0", "1, 0"})
        @DisplayName("Sources set up of which none ran are refused as already running")
        void sourcesSetUpButNoneRan_isRefusedAsRunning(int sourcesSetUp, int sourcesThatRan) {
            // Act: the outcome of the manual sync is checked.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureASourceRan(organizationId, sourcesSetUp, sourcesThatRan));

            // Assert: the admin is told a sync is already running.
            assertThat(refusal.getErrorCode())
                    .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_DISCOVERY_RUNNING.getCode());
        }

        @ParameterizedTest(name = "{0} set up, {1} ran")
        @CsvSource({"0, 0", "2, 1", "2, 2"})
        @DisplayName("A sync that ran a source, or an organization without sources, passes")
        void aSourceRanOrNoneSetUp_passes(int sourcesSetUp, int sourcesThatRan) {
            // Act and Assert: the outcome of the manual sync is accepted.
            assertThatCode(() -> validator.ensureASourceRan(organizationId, sourcesSetUp, sourcesThatRan))
                    .doesNotThrowAnyException();
        }
    }
}
