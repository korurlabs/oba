package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

// 3. Java SDK
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;

/**
 * Purpose:
 * Pins the review-due filter of the policy list: only an explicit true compares the next review date with the
 * day it is given, on or before that day, and null or false add no condition.
 *
 * Bigger picture:
 * The review-due list is what policy owners work through, and the day comes from the caller's UTC clock so the
 * filter and the dates the service writes agree. The test captures the predicate the specification builds from a
 * mocked Criteria API.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
class CompliancePolicySpecificationUnitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    private final UUID organizationId = UUID.randomUUID();

    private Root<CompliancePolicy> root;
    private CriteriaQuery<?> query;
    private CriteriaBuilder cb;
    private Path<Object> organizationPath;
    private Path<LocalDate> nextReviewPath;
    private Predicate organizationPredicate;
    private Predicate dueOnOrBeforeToday;
    private Predicate matchAll;
    private Predicate combined;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        root = mock(Root.class);
        query = mock(CriteriaQuery.class);
        cb = mock(CriteriaBuilder.class);
        organizationPath = mock(Path.class);
        nextReviewPath = mock(Path.class);
        organizationPredicate = mock(Predicate.class);
        dueOnOrBeforeToday = mock(Predicate.class);
        matchAll = mock(Predicate.class);
        combined = mock(Predicate.class);
        when(root.get(CompliancePolicyConstant.FIELD_ORGANIZATION_ID)).thenReturn(organizationPath);
        doReturn(nextReviewPath).when(root).get(CompliancePolicyConstant.FIELD_NEXT_REVIEW_ON);
        when(cb.equal(organizationPath, organizationId)).thenReturn(organizationPredicate);
        when(cb.conjunction()).thenReturn(matchAll);
        when(cb.lessThanOrEqualTo(nextReviewPath, TODAY)).thenReturn(dueOnOrBeforeToday);
        when(cb.and(any(Predicate.class), any(Predicate.class))).thenReturn(combined);
    }

    private Specification<CompliancePolicy> specWithReviewDue(Boolean reviewDue) {
        CompliancePolicyQueryRequest request = new CompliancePolicyQueryRequest();
        request.setReviewDue(reviewDue);
        return CompliancePolicySpecification.filterBy(organizationId, request, TODAY);
    }

    @Nested
    @DisplayName("Building the review-due filter")
    class FilterByReviewDue {

        @Test
        @DisplayName("reviewDue=true compares the next review with the given day, on or before it")
        void reviewDueTrue_comparesNextReviewWithTheGivenDay() {
            // Arrange: a request that asks for the due reviews.
            Specification<CompliancePolicy> specification = specWithReviewDue(Boolean.TRUE);

            // Act: the specification is turned into a predicate.
            Predicate predicate = specification.toPredicate(root, query, cb);

            // Assert: the next review is compared less than or equal to the given day.
            assertThat(predicate).isNotNull();
            verify(cb).lessThanOrEqualTo(nextReviewPath, TODAY);
        }

        @Test
        @DisplayName("reviewDue=false adds no review condition")
        void reviewDueFalse_addsNoReviewCondition() {
            // Arrange: a request that explicitly turns the filter off.
            Specification<CompliancePolicy> specification = specWithReviewDue(Boolean.FALSE);

            // Act: the specification is turned into a predicate.
            specification.toPredicate(root, query, cb);

            // Assert: the next review date is not compared.
            verify(cb, never()).lessThanOrEqualTo(any(Path.class), any(LocalDate.class));
        }

        @Test
        @DisplayName("reviewDue=null adds no review condition")
        void reviewDueNull_addsNoReviewCondition() {
            // Arrange: a request that does not mention the filter.
            Specification<CompliancePolicy> specification = specWithReviewDue(null);

            // Act: the specification is turned into a predicate.
            specification.toPredicate(root, query, cb);

            // Assert: the next review date is not compared.
            verify(cb, never()).lessThanOrEqualTo(any(Path.class), any(LocalDate.class));
        }

        @Test
        @DisplayName("A null request keeps only the organization filter, so no review condition applies")
        void nullRequest_keepsOnlyTheOrganization() {
            // Arrange: no query request at all.
            Specification<CompliancePolicy> specification =
                    CompliancePolicySpecification.filterBy(organizationId, null, TODAY);

            // Act: the specification is turned into a predicate.
            Predicate predicate = specification.toPredicate(root, query, cb);

            // Assert: the organization predicate is returned alone and the next review is not compared.
            assertThat(predicate).isSameAs(organizationPredicate);
            verify(cb, never()).lessThanOrEqualTo(any(Path.class), any(LocalDate.class));
        }

        @Test
        @DisplayName("A different day moves the comparison with it, so the filter always uses the day it is given")
        void anotherDay_isTheDayCompared() {
            // Arrange: the clock says it is one day later.
            LocalDate tomorrow = TODAY.plusDays(1);
            CompliancePolicyQueryRequest request = new CompliancePolicyQueryRequest();
            request.setReviewDue(Boolean.TRUE);
            when(cb.lessThanOrEqualTo(nextReviewPath, tomorrow)).thenReturn(dueOnOrBeforeToday);

            // Act: the specification is built with that day and evaluated.
            CompliancePolicySpecification.filterBy(organizationId, request, tomorrow)
                    .toPredicate(root, query, cb);

            // Assert: the comparison used the later day and not the first one.
            verify(cb).lessThanOrEqualTo(nextReviewPath, tomorrow);
            verify(cb, never()).lessThanOrEqualTo(nextReviewPath, TODAY);
        }
    }
}
