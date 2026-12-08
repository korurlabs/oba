package com.korur.oba.apps.kazan.backup.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupVaultConstant;
import com.korur.oba.apps.kazan.backup.constant.BackupVaultExceptionLogConstant;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.repository.BackupVaultRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Validator for the followed backup vaults. A vault is followed only while it has a live source, so a
 * discovery or an add that runs while its last source is removed meets a vault that is gone.
 */
@Component
@RequiredArgsConstructor
public class BackupVaultValidator {

    // Tags every log line of this validator with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupVaultValidator.class);

    // Reads the followed vaults.
    private final BackupVaultRepository vaultRepository;

    // Records each refusal.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures a vault is still followed and returns it.
     *
     * Bigger picture:
     * The hourly discovery holds only the vault id, and the vault row is deleted with its last live source, so
     * a discovery that starts after that removal is refused instead of adding sources to a vault no one follows.
     * The lookup takes no organization, because the id comes from Kazan itself, never from a request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vaultId ID of the vault
     * @return the vault
     * @throws NotFoundException if the vault is no longer followed
     */
    public BackupVault ensureVaultFollowed(UUID vaultId) {
        return vaultRepository.findById(vaultId)
                .orElseThrow(() -> {
                    loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, BackupVaultExceptionLogConstant.VAULT_NOT_FOUND,
                            vaultId);
                    return new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_VAULT_FOUND,
                            Map.of(BackupVaultConstant.FIELD_VAULT_ID, vaultId));
                });
    }
}
