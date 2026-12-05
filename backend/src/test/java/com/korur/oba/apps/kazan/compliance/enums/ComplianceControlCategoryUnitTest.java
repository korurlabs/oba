package com.korur.oba.apps.kazan.compliance.enums;

// 2. Third-party
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ComplianceControlCategoryUnitTest {

    @Test
    void values_declarationOrder_matchesDisplayOrder() {
        assertThat(ComplianceControlCategory.values()).containsExactly(
                ComplianceControlCategory.IDENTITY,
                ComplianceControlCategory.OFFICE,
                ComplianceControlCategory.NETWORK_EDGE,
                ComplianceControlCategory.CLOUD_PLATFORM,
                ComplianceControlCategory.APPLICATIONS,
                ComplianceControlCategory.DATA,
                ComplianceControlCategory.DEVICES,
                ComplianceControlCategory.DEVELOPMENT_SUPPLY_CHAIN,
                ComplianceControlCategory.DETECTION_RESPONSE,
                ComplianceControlCategory.COMPLIANCE);
    }
}
