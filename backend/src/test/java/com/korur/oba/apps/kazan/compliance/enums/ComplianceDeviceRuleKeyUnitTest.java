package com.korur.oba.apps.kazan.compliance.enums;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

/**
 * Purpose:
 * Pins that every device rule is evidence for the device controls.
 *
 * Bigger picture:
 * The category is fixed in code, so no device result can land on a control outside the device policy.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
class ComplianceDeviceRuleKeyUnitTest {

    @Nested
    @DisplayName("Linking a device rule to its controls")
    class GetControlCategory {

        @Test
        @DisplayName("Every device rule is evidence for the device controls")
        void everyRule_linksDeviceControls() {
            // Arrange: a list for the control category of every rule key.
            List<ComplianceControlCategory> categories = new ArrayList<>();

            // Act: each rule is asked for its control category.
            for (ComplianceDeviceRuleKey ruleKey : ComplianceDeviceRuleKey.values()) {
                categories.add(ruleKey.getControlCategory());
            }

            // Assert: every rule names the device controls.
            assertThat(categories).isNotEmpty().containsOnly(ComplianceControlCategory.DEVICES);
        }
    }
}
