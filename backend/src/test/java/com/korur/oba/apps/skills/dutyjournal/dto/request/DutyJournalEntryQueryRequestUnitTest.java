package com.korur.oba.apps.skills.dutyjournal.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Purpose:
 * Tests the order of a duty's journal, which is always newest first, and the first and last page and the largest
 * amount a reader may ask for.
 *
 * Bigger picture:
 * The database reads past every entry before the requested page, so a page without a maximum would let one reader keep
 * it busy.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("Asking for a page of a duty's journal")
class DutyJournalEntryQueryRequestUnitTest {

    // Newest first; entries of the same moment follow their id, highest first.
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    // Checks the request the way the endpoint does.
    private Set<ConstraintViolation<DutyJournalEntryQueryRequest>> findViolations(
            DutyJournalEntryQueryRequest request) {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            return validator.validate(request);
        }
    }

    @Nested
    @DisplayName("Building the order of the journal")
    class ToSort {

        @Test
        @DisplayName("Without a requested sort, entries come newest first, then by id from high to low")
        void noSortBy_ordersNewestFirstThenById() {
            // Arrange: a request that asks for no order
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();

            // Act: build the order of the journal
            Sort sort = request.toSort();

            // Assert: the newest entry comes first, and the id breaks ties
            assertThat(sort).isEqualTo(NEWEST_FIRST);
        }

        @Test
        @DisplayName("A request for the oldest entries first does not change the order")
        void requestedOldestFirst_keepsNewestFirst() {
            // Arrange: a request for the time of the entries, in ascending order
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();
            request.setSortBy("createdAt");
            request.setSortDirection("asc");

            // Act: build the order of the journal
            Sort sort = request.toSort();

            // Assert: the journal keeps its own order
            assertThat(sort).isEqualTo(NEWEST_FIRST);
        }
    }

    @Nested
    @DisplayName("Building the page to read")
    class ToPageable {

        @Test
        @DisplayName("The requested page and amount are the ones that are read, newest first")
        void requestedPageAndAmount_areRead() {
            // Arrange: a request for the third page of ten entries
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();
            request.setPage(3);
            request.setAmount(10);

            // Act: build the page to read
            Pageable pageable = request.toPageable();

            // Assert: it is the third page, which counts from zero here, with ten entries in the order of the journal
            assertThat(pageable.getPageNumber()).isEqualTo(2);
            assertThat(pageable.getPageSize()).isEqualTo(10);
            assertThat(pageable.getSort()).isEqualTo(NEWEST_FIRST);
        }

        @Test
        @DisplayName("Without a page or an amount, the first 25 entries are read")
        void noPageOrAmount_readsTheFirstTwentyFive() {
            // Arrange: a request that names no page and no amount
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();

            // Act: build the page to read
            Pageable pageable = request.toPageable();

            // Assert: it is the first page, which counts from zero here, with 25 entries
            assertThat(pageable.getPageNumber()).isZero();
            assertThat(pageable.getPageSize()).isEqualTo(25);
        }
    }

    @Nested
    @DisplayName("Checking which page and amount a reader asks for")
    class Validate {

        @Test
        @DisplayName("The last allowed page is accepted")
        void lastAllowedPage_isAccepted() {
            // Arrange: a request for page 10000
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();
            request.setPage(10000);

            // Act: check the request
            Set<ConstraintViolation<DutyJournalEntryQueryRequest>> violations = findViolations(request);

            // Assert: nothing is refused
            assertThat(violations).isEmpty();
        }

        @ParameterizedTest(name = "page {0}")
        @ValueSource(ints = {10001, Integer.MAX_VALUE})
        @DisplayName("A page after the last allowed one is refused, with the maximum as the only message")
        void pageAfterTheLastAllowedOne_isRefused(int tooHighPage) {
            // Arrange: a request for a page that is too high
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();
            request.setPage(tooHighPage);

            // Act: check the request
            Set<ConstraintViolation<DutyJournalEntryQueryRequest>> violations = findViolations(request);

            // Assert: only the maximum of the page is named
            assertThat(violations).extracting(ConstraintViolation::getMessage)
                    .containsExactly(DutyJournalConstant.PAGE_MAX_MESSAGE);
        }

        @Test
        @DisplayName("Page 0 is refused, because the first page is 1")
        void pageZero_isRefused() {
            // Arrange: a request for a page before the first one
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();
            request.setPage(0);

            // Act: check the request
            Set<ConstraintViolation<DutyJournalEntryQueryRequest>> violations = findViolations(request);

            // Assert: only the minimum of the page is named
            assertThat(violations).extracting(ConstraintViolation::getMessage)
                    .containsExactly(CommonConstant.PAGE_MIN_MESSAGE);
        }

        @Test
        @DisplayName("Fifty entries on a page are accepted")
        void largestAllowedAmount_isAccepted() {
            // Arrange: a request for 50 entries
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();
            request.setAmount(50);

            // Act: check the request
            Set<ConstraintViolation<DutyJournalEntryQueryRequest>> violations = findViolations(request);

            // Assert: nothing is refused
            assertThat(violations).isEmpty();
        }

        @Test
        @DisplayName("More than fifty entries on a page are refused")
        void amountAboveTheMaximum_isRefused() {
            // Arrange: a request for 51 entries
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();
            request.setAmount(51);

            // Act: check the request
            Set<ConstraintViolation<DutyJournalEntryQueryRequest>> violations = findViolations(request);

            // Assert: only the maximum of the amount is named
            assertThat(violations).extracting(ConstraintViolation::getMessage)
                    .containsExactly(CommonConstant.AMOUNT_MAX_MESSAGE);
        }

        @Test
        @DisplayName("A sort direction other than asc or desc is refused, although the journal ignores a valid one")
        void unknownSortDirection_isRefused() {
            // Arrange: a request with a direction that does not exist
            DutyJournalEntryQueryRequest request = new DutyJournalEntryQueryRequest();
            request.setSortDirection("sideways");

            // Act: check the request
            Set<ConstraintViolation<DutyJournalEntryQueryRequest>> violations = findViolations(request);

            // Assert: only the direction is refused
            assertThat(violations).extracting(ConstraintViolation::getMessage)
                    .containsExactly(CommonConstant.SORT_DIRECTION_MESSAGE);
        }
    }
}
