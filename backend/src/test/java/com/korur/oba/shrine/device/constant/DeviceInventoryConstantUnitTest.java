package com.korur.oba.shrine.device.constant;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Pins that the SecurityInfo inventory allowlist never admits a secret of the Mac.
 *
 * Bigger picture:
 * The escrowed recovery key is stored only by FileVault escrow; a secret added to the allowlist would
 * put it in the inventory table in a form any device read returns.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("The SecurityInfo inventory allowlist")
class DeviceInventoryConstantUnitTest {

    /**
     * Purpose:
     * The recovery key and the tokens of the Mac are never on the allowlist.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Test
    @DisplayName("The recovery key and the tokens of the Mac are never allowed")
    void secretsOfTheMac_areNeverAllowed() {
        // Arrange and Act: the allowlist inventory stores SecurityInfo by.
        // Assert: no secret field is on it, and the FileVault state Kazan needs is.
        assertThat(DeviceInventoryConstant.SECURITY_INFO_ALLOWED_FIELDS)
                .doesNotContain("FDE_PersonalRecoveryKeyCMS", "BootstrapToken", "PushMagic", "Token", "UnlockToken")
                .contains("FDE_Enabled");
    }
}
