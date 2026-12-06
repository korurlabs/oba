package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Pins the sorts of the requirement and framework lists: the offered fields apply,
 * anything else falls back to the default, and the id tie-break follows.
 *
 * Bigger picture:
 * {@link ComplianceRequirementQueryRequest} and {@link ComplianceFrameworkQueryRequest}
 * decide the order of the Statement of Applicability. Order comes only from the code
 * or title plus the sort direction, never from a stored position, so these tests keep
 * that contract stable for the web and CLI clients.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceRequirementQueryRequestUnitTest {

    /**
     * Purpose:
     * Checks that a request without a sort orders by framework key, then code, then id.
     *
     * Bigger picture:
     * The default is the document order an auditor expects; the id keeps paging stable
     * when two rows share a code.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void requirementSort_default_isFrameworkKeyThenCodeThenId() {
        assertThat(new ComplianceRequirementQueryRequest().toSort())
                .isEqualTo(Sort.by("framework.key", "code", "id"));
    }

    /**
     * Purpose:
     * Checks that sorting by code in descending direction is applied, with id ascending as the tie-break.
     *
     * Bigger picture:
     * Code is one of the two offered sort fields of the requirement list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void requirementSort_code_isApplied() {
        ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
        query.setSortBy("code");
        query.setSortDirection("desc");

        assertThat(query.toSort()).isEqualTo(Sort.by(Sort.Order.desc("code"), Sort.Order.asc("id")));
    }

    /**
     * Purpose:
     * Checks that sorting by title in descending direction is applied, with id ascending as the tie-break.
     *
     * Bigger picture:
     * Title is the second offered sort field of the requirement list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void requirementSort_title_isApplied() {
        ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
        query.setSortBy("title");
        query.setSortDirection("desc");

        assertThat(query.toSort()).isEqualTo(Sort.by(Sort.Order.desc("title"), Sort.Order.asc("id")));
    }

    /**
     * Purpose:
     * Checks that an unoffered sort field falls back to the default order and is reported as dropped.
     *
     * Bigger picture:
     * A client that asks for a field the list does not offer gets a predictable order and
     * can tell that its sort was ignored, instead of an error or an arbitrary order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void requirementSort_unofferedField_fallsBackAndIsReportedDropped() {
        ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
        query.setSortBy("theme");

        assertThat(query.toSort()).isEqualTo(Sort.by("framework.key", "code", "id"));
        assertThat(query.resolveDroppedSortField()).contains("theme");
    }

    /**
     * Purpose:
     * Checks that the framework list sorts by name by default, offers key, and falls back for any other field.
     *
     * Bigger picture:
     * Frameworks are few and listed by name in the framework picker; key is the only other
     * order a client may ask for.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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
