package com.korur.oba.dojo.dto;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.dto.request.PlanQueryRequest;
import com.korur.oba.apps.kazan.vulnerability.dto.request.VulnerabilityQueryRequest;
import com.korur.oba.apps.otak.event.dto.request.EventQueryRequest;
import com.korur.oba.apps.otak.event.enums.EventPeriod;

/**
 * Unit tests of QuerySortRequest.toSort(), resolveDroppedSortField() and QueryRequest.toPageable(),
 * ported from the SortQueryRequest tests of fepatex. A small sample entity covers a top-level and a
 * nested property path; the real vulnerability, event and plan requests cover the hooks.
 */
class QuerySortRequestUnitTest {

    /** The owner of a sample row, reached through the nested path owner.email. */
    static class SampleOwner {
        private String email;
    }

    /** The entity sortBy of the sample requests is checked against. */
    static class SampleEntity {
        private UUID id;
        private String name;
        private Instant createdAt;
        private SampleOwner owner;
        private List<SampleOwner> watchers;
    }

    /** A request with the inherited default, id ascending. */
    static class SampleQueryRequest extends QueryRequest {
        @Override
        protected Class<?> getSortEntityClass() {
            return SampleEntity.class;
        }
    }

    /** A request that overrides the default, newest first. */
    static class NewestFirstQueryRequest extends SampleQueryRequest {
        @Override
        protected Sort defaultSort() {
            return Sort.by(Sort.Direction.DESC, "createdAt");
        }
    }

    private static SampleQueryRequest request(String sortBy, String sortDirection) {
        SampleQueryRequest request = new SampleQueryRequest();
        request.setSortBy(sortBy);
        request.setSortDirection(sortDirection);
        return request;
    }

    @Test
    void toSort_validField_sortsByItThenIdAscending() {
        Sort sort = request("name", "desc").toSort();

        assertThat(sort).isEqualTo(Sort.by(Sort.Order.desc("name"), Sort.Order.asc("id")));
    }

    @Test
    void toSort_nestedPath_isHonoured() {
        Sort sort = request("owner.email", "asc").toSort();

        assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("owner.email"), Sort.Order.asc("id")));
    }

    @Test
    void toSort_capitalisedField_appliesTheCanonicalPath() {
        Sort sort = request("Name", "asc").toSort();

        assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"doesNotExist", "owner.unknown", "..", "owner.", "_", "owner_email", "name;drop", "na me"})
    void toSort_unknownField_fallsBackToTheDefault(String sortBy) {
        Sort sort = request(sortBy, "desc").toSort();

        assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("id")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"name.bytes", "createdAt.epochSecond", "owner.email.bytes", "watchers",
            "watchers.email"})
    void toSort_pathIntoAValueTypeOrACollection_fallsBackToTheDefault(String sortBy) {
        SampleQueryRequest request = request(sortBy, "asc");

        assertThat(request.toSort()).isEqualTo(Sort.by(Sort.Order.asc("id")));
        assertThat(request.resolveDroppedSortField()).contains(sortBy);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void toSort_noField_fallsBackToTheDefault(String sortBy) {
        assertThat(request(sortBy, "desc").toSort()).isEqualTo(Sort.by(Sort.Order.asc("id")));
    }

    @Test
    void toSort_noDirection_isAscending() {
        assertThat(request("name", null).toSort())
                .isEqualTo(Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
    }

    @Test
    void toSort_directionInAnyCase_isHonoured() {
        assertThat(request("name", "DESC").toSort().getOrderFor("name").isDescending()).isTrue();
    }

    @Test
    void toSort_explicitId_isNotDoubledByTheTieBreak() {
        assertThat(request("id", "desc").toSort()).isEqualTo(Sort.by(Sort.Order.desc("id")));
    }

    @Test
    void toSort_defaultOverride_isUsedWhenNoValidFieldIsGiven() {
        NewestFirstQueryRequest request = new NewestFirstQueryRequest();
        request.setSortBy("doesNotExist");

        assertThat(request.toSort()).isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
    }

    @Test
    void toSort_defaultOverride_stillHonoursAValidField() {
        NewestFirstQueryRequest request = new NewestFirstQueryRequest();
        request.setSortBy("name");

        assertThat(request.toSort()).isEqualTo(Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
    }

    @Test
    void resolveDroppedSortField_unknownField_returnsIt() {
        assertThat(request("doesNotExist", null).resolveDroppedSortField()).contains("doesNotExist");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "name", "owner.email"})
    void resolveDroppedSortField_noOrValidField_isEmpty(String sortBy) {
        assertThat(request(sortBy, null).resolveDroppedSortField()).isEqualTo(Optional.empty());
    }

    @Test
    void toPageable_pageAndAmount_becomeAZeroBasedPageWithTheSort() {
        SampleQueryRequest request = request("name", "asc");
        request.setPage(3);
        request.setAmount(10);

        Pageable pageable = request.toPageable();

        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(10);
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
    }

    @Test
    void toPageable_amountOverriddenBySubclass_readsTheOverride() {
        PlanQueryRequest request = new PlanQueryRequest();
        request.setAmount(80);

        assertThat(request.toPageable().getPageSize()).isEqualTo(80);
    }

    @Test
    void toSort_toSortPropertyHook_mapsTheApiNameToTheEntityField() {
        VulnerabilityQueryRequest request = new VulnerabilityQueryRequest();
        request.setSortBy("key");
        request.setSortDirection("asc");

        assertThat(request.toSort()).isEqualTo(Sort.by(Sort.Order.asc("number"), Sort.Order.asc("id")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"organizationId", "createdBy", "number", "id"})
    void toSort_toSortPropertyHook_dropsAFieldTheListDoesNotOffer(String sortBy) {
        VulnerabilityQueryRequest request = new VulnerabilityQueryRequest();
        request.setSortBy(sortBy);

        assertThat(request.toSort()).isEqualTo(Sort.by(Sort.Order.desc("impactScore"), Sort.Order.desc("number"),
                Sort.Order.asc("id")));
        assertThat(request.resolveDroppedSortField()).contains(sortBy);
    }

    @Test
    void toSort_tieBreakHook_appendsItsKeysBeforeTheId() {
        VulnerabilityQueryRequest request = new VulnerabilityQueryRequest();
        request.setSortBy("title");

        assertThat(request.toSort()).isEqualTo(Sort.by(Sort.Order.asc("title"), Sort.Order.desc("number"),
                Sort.Order.asc("id")));
    }

    @Test
    void toSort_fixedOrderList_ignoresAValidFieldAndKeepsItsIdTieBreak() {
        EventQueryRequest request = new EventQueryRequest();
        request.setSortBy("name");
        request.setSortDirection("asc");

        assertThat(request.toSort()).isEqualTo(Sort.by(Sort.Order.desc("startDate"), Sort.Order.desc("id")));
    }

    @Test
    void toSort_defaultThatReadsTheRequest_followsIt() {
        EventQueryRequest request = new EventQueryRequest();
        request.setPeriod(EventPeriod.UPCOMING);
        request.setToday(LocalDate.of(2026, 12, 5));

        assertThat(request.toSort()).isEqualTo(Sort.by(Sort.Order.asc("startDate"), Sort.Order.asc("name"),
                Sort.Order.asc("id")));
    }
}
