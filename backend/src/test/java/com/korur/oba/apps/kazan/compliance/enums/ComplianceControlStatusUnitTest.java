package com.korur.oba.apps.kazan.compliance.enums;

// 2. Third-party
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ComplianceControlStatusUnitTest {

    @ParameterizedTest
    @CsvSource({
            "TODO,NOT_STARTED", "NOT_APPLICABLE,NOT_APPLICABLE", "PASS,DONE", "PARTIAL,DONE", "FAIL,DONE",
            "NO_LICENSE,DONE"
    })
    void fromOutcome_everyOutcome_returnsTheStatusItImplies(ComplianceControlOutcome outcome,
                                                            ComplianceControlStatus expected) {
        assertThat(ComplianceControlStatus.fromOutcome(outcome)).isEqualTo(expected);
    }
}
