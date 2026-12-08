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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.repository.BackupVaultRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the check that a backup vault is still followed.
 *
 * Bigger picture:
 * A vault exists only while it has a live source, so a discovery or a failure record that arrives after its last source
 * was removed must be refused and store nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Backup vault checks")
class BackupVaultValidatorUnitTest {

    private final UUID vaultId = UUID.randomUUID();

    @Mock
    private BackupVaultRepository vaultRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private BackupVaultValidator validator;

    @Nested
    @DisplayName("Ensuring a vault is followed")
    class EnsureVaultFollowed {

        @Test
        @DisplayName("A vault that is followed is returned")
        void followedVault_returnsIt() {
            // Arrange
            BackupVault vault = BackupVault.builder().name("prod-backups").build();
            when(vaultRepository.findById(vaultId)).thenReturn(Optional.of(vault));

            // Act
            BackupVault found = validator.ensureVaultFollowed(vaultId);

            // Assert
            assertThat(found).isSameAs(vault);
        }

        @Test
        @DisplayName("A vault that is no longer followed is refused as not found")
        void vaultNoLongerFollowed_throwsNotFound() {
            // Arrange
            when(vaultRepository.findById(vaultId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureVaultFollowed(vaultId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertThat(((ApplicationException) exception).getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.NOT_BACKUP_VAULT_FOUND.getCode()));
        }
    }
}
