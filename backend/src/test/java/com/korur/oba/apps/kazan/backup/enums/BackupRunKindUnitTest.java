package com.korur.oba.apps.kazan.backup.enums;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK

// 4. Internal

class BackupRunKindUnitTest {

    @ParameterizedTest
    @CsvSource({
            "Full, FULL",
            "Customer On-Demand, ON_DEMAND"
    })
    void fromAzureBackupType_documentedType_returnsItsKind(String backupType, BackupRunKind kind) {
        assertThat(BackupRunKind.fromAzureBackupType(backupType)).contains(kind);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "Incremental", "full", "Customer On-demand"})
    void fromAzureBackupType_undocumentedOrMissingType_isEmpty(String backupType) {
        assertThat(BackupRunKind.fromAzureBackupType(backupType)).isEmpty();
    }
}
