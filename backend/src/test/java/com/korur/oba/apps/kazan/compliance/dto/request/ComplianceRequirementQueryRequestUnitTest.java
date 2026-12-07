package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
     * Groups the cases of ordering the requirement list.
     *
     * Bigger picture:
     * The order of the Statement of Applicability comes only from the code or title and the sort direction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("Ordering the requirement list")
    class RequirementSort {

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
        @DisplayName("Without a chosen sort, requirements are ordered by framework key, then code, then id")
        void defaultSort_isFrameworkKeyThenCodeThenId() {
            // Arrange
            // A member asks for the list without choosing a sort.
            ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();

            // Act: the list order is worked out for the request.
            Sort sort = query.toSort();

            // Assert: the order is the document order, with the id as the last tie-break.
            assertThat(sort).isEqualTo(Sort.by("frameworkId", "code", "id"));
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
        @DisplayName("Sorting by code, descending, is applied with the id ascending as the tie-break")
        void sortByCode_isApplied() {
            // Arrange
            // A member asks for the highest codes first.
            ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
            query.setSortBy("code");
            query.setSortDirection("desc");

            // Act: the list order is worked out for the request.
            Sort sort = query.toSort();

            // Assert: codes run downwards and rows with the same code keep a stable order by id.
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.desc("code"), Sort.Order.asc("id")));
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
        @DisplayName("Sorting by title, descending, is applied with the id ascending as the tie-break")
        void sortByTitle_isApplied() {
            // Arrange
            // A member asks for the titles from the end of the alphabet.
            ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
            query.setSortBy("title");
            query.setSortDirection("desc");

            // Act: the list order is worked out for the request.
            Sort sort = query.toSort();

            // Assert: titles run downwards and rows with the same title keep a stable order by id.
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.desc("title"), Sort.Order.asc("id")));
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
        @DisplayName("A sort field the list does not offer falls back to the default order and is reported as dropped")
        void unofferedField_fallsBackAndIsReportedDropped() {
            // Arrange
            // A member asks to sort by a field the list does not offer.
            ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
            query.setSortBy("theme");

            // Act: the list order is worked out for the request.
            Sort sort = query.toSort();

            // Assert: the default order applies and the client can tell its sort was ignored.
            assertThat(sort).isEqualTo(Sort.by("frameworkId", "code", "id"));
            assertThat(query.resolveDroppedSortField()).contains("theme");
        }
    }

    /**
     * Purpose:
     * Groups the cases of ordering the framework list.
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
    @Nested
    @DisplayName("Ordering the framework list")
    class FrameworkSort {

        /**
         * Purpose:
         * Checks that the framework list sorts by name by default.
         *
         * Bigger picture:
         * The framework picker lists frameworks by name.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("Without a chosen sort, frameworks are ordered by name, then id")
        void defaultSort_isNameThenId() {
            // Arrange
            // A member asks for the frameworks without choosing a sort.
            ComplianceFrameworkQueryRequest query = new ComplianceFrameworkQueryRequest();

            // Act: the list order is worked out for the request.
            Sort sort = query.toSort();

            // Assert: the order is by name, with the id as the tie-break.
            assertThat(sort).isEqualTo(Sort.by("name", "id"));
        }

        /**
         * Purpose:
         * Checks that the framework list offers key as a sort field.
         *
         * Bigger picture:
         * Key is the only other order a client may ask for.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("Sorting by key is offered and applied")
        void sortByKey_isApplied() {
            // Arrange
            // A member asks for the frameworks ordered by key.
            ComplianceFrameworkQueryRequest query = new ComplianceFrameworkQueryRequest();
            query.setSortBy("key");

            // Act: the list order is worked out for the request.
            Sort sort = query.toSort();

            // Assert: the order is by key, with the id as the tie-break.
            assertThat(sort).isEqualTo(Sort.by("key", "id"));
        }

        /**
         * Purpose:
         * Checks that any other framework sort field falls back to the default.
         *
         * Bigger picture:
         * A client that asks for a field the list does not offer gets the name order.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A sort field the list does not offer falls back to the name order")
        void unofferedField_fallsBackToTheNameOrder() {
            // Arrange
            // A member asks to sort frameworks by publisher, which the list does not offer.
            ComplianceFrameworkQueryRequest query = new ComplianceFrameworkQueryRequest();
            query.setSortBy("publisher");

            // Act: the list order is worked out for the request.
            Sort sort = query.toSort();

            // Assert: the default name order applies.
            assertThat(sort).isEqualTo(Sort.by("name", "id"));
        }
    }
}
