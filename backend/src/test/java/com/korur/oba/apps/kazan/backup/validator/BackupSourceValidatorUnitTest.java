package com.korur.oba.apps.kazan.backup.validator;

// 1. Framework-level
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
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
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

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private BackupSourceValidator validator;

    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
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
                    .satisfies(exception -> assertCode(exception, ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND));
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
