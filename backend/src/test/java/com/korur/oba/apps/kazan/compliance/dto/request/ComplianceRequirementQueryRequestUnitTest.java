package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The sorts of the requirement and framework lists: the offered fields apply, anything else falls back to the
 * default, and the id tie-break follows.
 */
class ComplianceRequirementQueryRequestUnitTest {

    @Test
    void requirementSort_default_isFrameworkKeyThenCodeThenId() {
        assertThat(new ComplianceRequirementQueryRequest().toSort())
                .isEqualTo(Sort.by("framework.key", "code", "id"));
    }

    @Test
    void requirementSort_code_isApplied() {
        ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
        query.setSortBy("code");
        query.setSortDirection("desc");

        assertThat(query.toSort()).isEqualTo(Sort.by(Sort.Order.desc("code"), Sort.Order.asc("id")));
    }

    @Test
    void requirementSort_title_isApplied() {
        ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
        query.setSortBy("title");
        query.setSortDirection("desc");

        assertThat(query.toSort()).isEqualTo(Sort.by(Sort.Order.desc("title"), Sort.Order.asc("id")));
    }

    @Test
    void requirementSort_unofferedField_fallsBackAndIsReportedDropped() {
        ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
        query.setSortBy("theme");

        assertThat(query.toSort()).isEqualTo(Sort.by("framework.key", "code", "id"));
        assertThat(query.resolveDroppedSortField()).contains("theme");
    }

    @Test
    void frameworkSort_defaultIsNameAndKeyIsOffered() {
        ComplianceFrameworkQueryRequest query = new ComplianceFrameworkQueryRequest();
        assertThat(query.toSort()).isEqualTo(Sort.by("name", "id"));

        query.setSortBy("key");
        assertThat(query.toSort()).isEqualTo(Sort.by("key", "id"));

        query.setSortBy("publisher");
        assertThat(query.toSort()).isEqualTo(Sort.by("name", "id"));
    }
}
