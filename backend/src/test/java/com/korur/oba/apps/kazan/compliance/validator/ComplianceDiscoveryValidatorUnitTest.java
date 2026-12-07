package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the rule of a manual discovery sync: it is refused only when sources are set up and none of them ran.
 *
 * Bigger picture:
 * A refusal tells the admin to wait for the sync that holds the sources; an organization without sources must not
 * see that refusal, since there is nothing to wait for.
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

    // The validator under test, with a mocked log.
    private final ComplianceDiscoveryValidator validator = new ComplianceDiscoveryValidator(mock(LoggingService.class));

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
