package com.korur.oba.apps.otak.fact.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.FactConstant;
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Purpose:
 * Tests the order of the facts list, which is always by key and then by id, the bounds of its end date filter, and the
 * refusal of a sort direction that does not exist.
 *
 * Bigger picture:
 * The order decides which facts are on which page, so a caller must not be able to change it.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
@DisplayName("Ordering the facts list")
class FactQueryRequestUnitTest {

    /**
     * Purpose:
     * Tests the order that a request gives the list, with and without a requested sort.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    @Nested
    @DisplayName("Building the order of the facts list")
    class ToSort {

        @Test
        @DisplayName("Without a requested sort, facts are ordered by key, then by id")
        void noSortBy_ordersByKeyThenId() {
            // Arrange: a request that asks for no order
            FactQueryRequest request = new FactQueryRequest();

            // Act: build the order of the list
            Sort sort = request.toSort();

            // Assert: the key comes first and the id second, both ascending
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("key"), Sort.Order.asc("id")));
        }

        @Test
        @DisplayName("A requested sort does not change the order, even when it names a real field of a fact")
        void requestedSortBy_keepsTheFixedOrder() {
            // Arrange: a request for another field of a fact, in descending order
            FactQueryRequest request = new FactQueryRequest();
            request.setSortBy("latestVersionNumber");
            request.setSortDirection("desc");

            // Act: build the order of the list
            Sort sort = request.toSort();

            // Assert: the list keeps its own order
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("key"), Sort.Order.asc("id")));
        }
    }

    @Nested
    @DisplayName("Checking what a request of the facts list asks for")
    class Validate {

        @Test
        @DisplayName("A sort direction other than asc or desc is refused, although the list ignores a valid one")
        void unknownSortDirection_isRefused() {
            // Arrange: a request with a direction that does not exist
            FactQueryRequest request = new FactQueryRequest();
            request.setSortDirection("sideways");

            // Act: check the request the way the endpoint does
            Set<ConstraintViolation<FactQueryRequest>> violations;
            try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
                Validator validator = factory.getValidator();
                violations = validator.validate(request);
            }

            // Assert: only the direction is refused
            assertThat(violations).extracting(ConstraintViolation::getMessage)
                    .containsExactly(CommonConstant.SORT_DIRECTION_MESSAGE);
        }

        @Test
        @DisplayName("A request without parameters sets no filter")
        void noParameters_setsNoFilter() {
            // Arrange and act: a request that asks for nothing
            FactQueryRequest request = new FactQueryRequest();

            // Assert: no filter has a value
            assertThat(request.getStatus()).isNull();
            assertThat(request.getEndsWithinDays()).isNull();
            assertThat(request.getEnded()).isNull();
        }

        @ParameterizedTest(name = "{0}")
        @NullSource
        @ValueSource(ints = {0, 365})
        @DisplayName("No number of days, today only and a full year are accepted")
        void daysWithinBounds_areAccepted(Integer days) {
            // Arrange: a request for facts that end within these days
            FactQueryRequest request = new FactQueryRequest();
            request.setEndsWithinDays(days);

            // Act: check the request the way the endpoint does
            Set<ConstraintViolation<FactQueryRequest>> violations = validate(request);

            // Assert: nothing is refused
            assertThat(violations).isEmpty();
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "-1, " + FactConstant.ENDS_WITHIN_DAYS_MIN_MESSAGE,
                "366, " + FactConstant.ENDS_WITHIN_DAYS_MAX_MESSAGE})
        @DisplayName("A number of days below 0 or above 365 is refused with its message")
        void daysOutsideBounds_areRefused(int days, String message) {
            // Arrange: a request for facts that end within these days
            FactQueryRequest request = new FactQueryRequest();
            request.setEndsWithinDays(days);

            // Act: check the request the way the endpoint does
            Set<ConstraintViolation<FactQueryRequest>> violations = validate(request);

            // Assert: only the number of days is refused
            assertThat(violations).extracting(ConstraintViolation::getMessage).containsExactly(message);
        }

        private Set<ConstraintViolation<FactQueryRequest>> validate(FactQueryRequest request) {
            try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
                Validator validator = factory.getValidator();
                return validator.validate(request);
            }
        }
    }
}
