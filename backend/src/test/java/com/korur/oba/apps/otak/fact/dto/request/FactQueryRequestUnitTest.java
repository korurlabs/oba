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

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Purpose:
 * Tests the order of the facts list, which is always by key and then by id, and the refusal of a sort direction
 * that does not exist.
 *
 * Bigger picture:
 * The order decides which facts are on which page, so a caller must not be able to change it.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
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
    }
}
