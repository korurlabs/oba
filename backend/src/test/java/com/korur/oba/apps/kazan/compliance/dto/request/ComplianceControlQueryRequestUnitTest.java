package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The control list keeps one fixed order, category then number, whatever sortBy asks.
 */
class ComplianceControlQueryRequestUnitTest {

    private static final Sort FIXED = Sort.by("category", "number", "id");

    @Test
    void toSort_noSortBy_isCategoryThenNumberThenId() {
        assertThat(new ComplianceControlQueryRequest().toSort()).isEqualTo(FIXED);
    }

    @Test
    void toSort_anySortBy_keepsTheFixedOrderAndReportsItDropped() {
        ComplianceControlQueryRequest query = new ComplianceControlQueryRequest();
        query.setSortBy("name");
        query.setSortDirection("desc");

        assertThat(query.toSort()).isEqualTo(FIXED);
        assertThat(query.resolveDroppedSortField()).contains("name");
    }
}
