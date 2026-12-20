package com.korur.oba.shrine.device.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Unit tests of {@link DeviceCommandQueryRequest}: the sort of a Mac's command history.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Sorting a Mac's command history")
class DeviceCommandQueryRequestUnitTest {

    /**
     * Purpose:
     * The sort built from sortBy and sortDirection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("toSort")
    class ToSort {

        /**
         * Purpose:
         * Without a sortBy the history is newest first, then by id.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Without a sortBy, sorts newest first then by id")
        void noSortBy_sortsNewestFirst() {
            // Arrange
            DeviceCommandQueryRequest request = new DeviceCommandQueryRequest();

            // Act
            Sort sort = request.toSort();

            // Assert
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
        }

        /**
         * Purpose:
         * An offered field sorts in the requested direction, then by id.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Completion ascending sorts by it, then id")
        void completedAtAsc_sortsByIt() {
            // Arrange
            DeviceCommandQueryRequest request = new DeviceCommandQueryRequest();
            request.setSortBy("completedAt");
            request.setSortDirection("asc");

            // Act
            Sort sort = request.toSort();

            // Assert
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("completedAt"), Sort.Order.asc("id")));
        }

        /**
         * Purpose:
         * A field of the entity the history does not offer, such as the error chain, falls back to the default.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A field the history does not offer sorts newest first")
        void notOfferedField_sortsByDefault() {
            // Arrange
            DeviceCommandQueryRequest request = new DeviceCommandQueryRequest();
            request.setSortBy("errorChain");

            // Act
            Sort sort = request.toSort();

            // Assert
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
        }
    }
}
