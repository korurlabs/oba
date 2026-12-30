package com.korur.oba.apps.otak.fact.specification.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.dto.request.FactQueryRequest;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.apps.otak.fact.specification.FactSpecification;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves which facts the filters of the list find: by status, ending soon, ended, their combinations and the
 * organization.
 *
 * Bigger picture:
 * Runs against the migrated PostgreSQL schema, because the filters are subqueries on the versions of a fact. Today is
 * fixed, so the first and the last day of a range are tested without depending on midnight.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
class FactSpecificationIT extends ObaIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 4);
    private static final Instant DECIDED_AT = Instant.parse("2026-10-01T09:00:00Z");
    private static final String KEY_A = "SAMPLE-KEY-A";
    private static final String KEY_B = "SAMPLE-KEY-B";
    private static final String KEY_C = "SAMPLE-KEY-C";

    @Autowired private FactRepository factRepository;
    @Autowired private FactVersionRepository factVersionRepository;

    private UUID organizationId;

    @BeforeEach
    void setUp() {
        organizationId = createOrganization().getId();
    }

    private Fact saveFact(UUID ownerOrganizationId, String key) {
        return factRepository.saveAndFlush(Fact.builder().organizationId(ownerOrganizationId).key(key)
                .latestVersionNumber(1).build());
    }

    private Fact saveFact(String key) {
        return saveFact(organizationId, key);
    }

    // The moments follow the status, as the database requires.
    private void saveVersion(Fact fact, int versionNumber, FactStatus status, LocalDate endDate) {
        Instant approvedAt = null;
        Instant retiredAt = null;
        if (status == FactStatus.APPROVED) {
            approvedAt = DECIDED_AT;
        }
        if (status == FactStatus.RETIRED) {
            retiredAt = DECIDED_AT;
        }
        factVersionRepository.saveAndFlush(FactVersion.builder().fact(fact).organizationId(fact.getOrganizationId())
                .versionNumber(versionNumber).text("Sample text").source("Sample source").endDate(endDate)
                .visibility(FactVisibility.INTERNAL).status(status).approvedAt(approvedAt).retiredAt(retiredAt)
                .build());
    }

    private void saveFactWithVersion(String key, FactStatus status, LocalDate endDate) {
        saveVersion(saveFact(key), 1, status, endDate);
    }

    private FactQueryRequest aRequest(FactStatus status, Integer endsWithinDays, Boolean ended) {
        FactQueryRequest request = new FactQueryRequest();
        request.setStatus(status);
        request.setEndsWithinDays(endsWithinDays);
        request.setEnded(ended);
        return request;
    }

    private Page<Fact> findPage(FactQueryRequest request, int page, int size) {
        return factRepository.findAll(FactSpecification.filterBy(organizationId, request, TODAY),
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "key")));
    }

    private List<String> findKeys(FactQueryRequest request) {
        return findPage(request, 0, 50).map(Fact::getKey).getContent();
    }

    @Nested
    @DisplayName("Filtering by status")
    class ByStatus {

        @Test
        @DisplayName("Any version of a fact counts, not only the newest one")
        void anyVersionInTheStatus_matches() {
            // Arrange: one fact has an approved version under an open proposal, another one only a proposal.
            Fact approvedAndProposed = saveFact(KEY_A);
            saveVersion(approvedAndProposed, 1, FactStatus.APPROVED, TODAY);
            saveVersion(approvedAndProposed, 2, FactStatus.PROPOSED, TODAY);
            saveFactWithVersion(KEY_B, FactStatus.PROPOSED, TODAY);

            // Act: ask for each status.
            List<String> approved = findKeys(aRequest(FactStatus.APPROVED, null, null));
            List<String> proposed = findKeys(aRequest(FactStatus.PROPOSED, null, null));
            List<String> retired = findKeys(aRequest(FactStatus.RETIRED, null, null));

            // Assert: a fact matches every status that one of its versions has.
            assertThat(approved).containsExactly(KEY_A);
            assertThat(proposed).containsExactly(KEY_A, KEY_B);
            assertThat(retired).isEmpty();
        }

        @Test
        @DisplayName("A fact with several matching versions comes once, and the total counts facts over both pages")
        void severalMatchingVersions_countTheFactOnce() {
            // Arrange: one fact has two retired versions, and two others have one each.
            Fact retiredTwice = saveFact(KEY_A);
            saveVersion(retiredTwice, 1, FactStatus.RETIRED, TODAY);
            saveVersion(retiredTwice, 2, FactStatus.RETIRED, TODAY);
            saveFactWithVersion(KEY_B, FactStatus.RETIRED, TODAY);
            saveFactWithVersion(KEY_C, FactStatus.RETIRED, TODAY);
            FactQueryRequest request = aRequest(FactStatus.RETIRED, null, null);

            // Act: read both pages of two facts.
            Page<Fact> firstPage = findPage(request, 0, 2);
            Page<Fact> secondPage = findPage(request, 1, 2);

            // Assert: three facts, none of them twice.
            assertThat(firstPage.getContent()).extracting(Fact::getKey).containsExactly(KEY_A, KEY_B);
            assertThat(secondPage.getContent()).extracting(Fact::getKey).containsExactly(KEY_C);
            assertThat(firstPage.getTotalElements()).isEqualTo(3);
            assertThat(secondPage.getTotalElements()).isEqualTo(3);
        }
    }

    @Nested
    @DisplayName("Filtering by facts that end soon")
    class EndingWithin {

        @ParameterizedTest(name = "{0} days from today")
        @ValueSource(ints = {0, 30})
        @DisplayName("Today and the last day of the range are included")
        void endDateOnTheEdges_matches(int daysFromToday) {
            // Arrange: an approved version ends on this day.
            saveFactWithVersion(KEY_A, FactStatus.APPROVED, TODAY.plusDays(daysFromToday));

            // Act: ask for the facts that end within 30 days.
            List<String> keys = findKeys(aRequest(null, 30, null));

            // Assert: the fact is found.
            assertThat(keys).containsExactly(KEY_A);
        }

        @ParameterizedTest(name = "{0} days from today")
        @ValueSource(ints = {-1, 31})
        @DisplayName("Yesterday and the day after the range are left out")
        void endDateOutsideTheRange_doesNotMatch(int daysFromToday) {
            // Arrange: an approved version ends on this day.
            saveFactWithVersion(KEY_A, FactStatus.APPROVED, TODAY.plusDays(daysFromToday));

            // Act: ask for the facts that end within 30 days.
            List<String> keys = findKeys(aRequest(null, 30, null));

            // Assert: nothing is found.
            assertThat(keys).isEmpty();
        }

        @Test
        @DisplayName("Zero days finds the facts that end today and not those that end tomorrow")
        void zeroDays_findsTodayOnly() {
            // Arrange: one approved version ends today and another one tomorrow.
            saveFactWithVersion(KEY_A, FactStatus.APPROVED, TODAY);
            saveFactWithVersion(KEY_B, FactStatus.APPROVED, TODAY.plusDays(1));

            // Act: ask for the facts that end within 0 days.
            List<String> keys = findKeys(aRequest(null, 0, null));

            // Assert: only the one of today.
            assertThat(keys).containsExactly(KEY_A);
        }

        @Test
        @DisplayName("A proposed or retired version in the range does not make its fact end soon")
        void versionThatDoesNotHold_doesNotMatch() {
            // Arrange: one version in the range is only proposed, and another one is retired.
            saveFactWithVersion(KEY_A, FactStatus.PROPOSED, TODAY.plusDays(1));
            saveFactWithVersion(KEY_B, FactStatus.RETIRED, TODAY.plusDays(1));

            // Act: ask for the facts that end within 30 days.
            List<String> keys = findKeys(aRequest(null, 30, null));

            // Assert: nothing is found.
            assertThat(keys).isEmpty();
        }
    }

    @Nested
    @DisplayName("Filtering by ended facts")
    class Ended {

        @Test
        @DisplayName("A fact that ended yesterday matches, and one that ends today or has an old retired version not")
        void onlyAnApprovedVersionBeforeToday_matches() {
            // Arrange: approved versions that ended yesterday and end today, and an old retired version.
            saveFactWithVersion(KEY_A, FactStatus.APPROVED, TODAY.minusDays(1));
            saveFactWithVersion(KEY_B, FactStatus.APPROVED, TODAY);
            saveFactWithVersion(KEY_C, FactStatus.RETIRED, TODAY.minusYears(1));

            // Act: ask for the ended facts.
            List<String> keys = findKeys(aRequest(null, null, true));

            // Assert: only the one of yesterday.
            assertThat(keys).containsExactly(KEY_A);
        }

        @ParameterizedTest(name = "ended={0}")
        @NullSource
        @ValueSource(booleans = false)
        @DisplayName("Without ended=true, ended and current facts are both listed")
        void endedNotTrue_filtersNothing(Boolean ended) {
            // Arrange: one fact has ended and another one has not.
            saveFactWithVersion(KEY_A, FactStatus.APPROVED, TODAY.minusDays(1));
            saveFactWithVersion(KEY_B, FactStatus.APPROVED, TODAY.plusDays(1));

            // Act: ask without the filter.
            List<String> keys = findKeys(aRequest(null, null, ended));

            // Assert: both are found.
            assertThat(keys).containsExactly(KEY_A, KEY_B);
        }
    }

    @Nested
    @DisplayName("Combining the filters")
    class Combined {

        @Test
        @DisplayName("Proposed together with ended finds the ended facts whose renewal waits for a decision")
        void proposedAndEnded_findsEndedFactsWithAProposal() {
            // Arrange: two facts have ended and one of them has a proposal. A third has a proposal and has not ended.
            Fact renewalOpen = saveFact(KEY_A);
            saveVersion(renewalOpen, 1, FactStatus.APPROVED, TODAY.minusDays(1));
            saveVersion(renewalOpen, 2, FactStatus.PROPOSED, TODAY.plusYears(1));
            saveFactWithVersion(KEY_B, FactStatus.APPROVED, TODAY.minusDays(1));
            saveFactWithVersion(KEY_C, FactStatus.PROPOSED, TODAY.plusYears(1));

            // Act: ask for proposed and ended.
            List<String> keys = findKeys(aRequest(FactStatus.PROPOSED, null, true));

            // Assert: only the ended fact with a proposal.
            assertThat(keys).containsExactly(KEY_A);
        }

        @Test
        @DisplayName("Ending soon together with ended matches nothing")
        void endingSoonAndEnded_isEmpty() {
            // Arrange: one fact ends soon and another one has ended.
            saveFactWithVersion(KEY_A, FactStatus.APPROVED, TODAY.plusDays(1));
            saveFactWithVersion(KEY_B, FactStatus.APPROVED, TODAY.minusDays(1));

            // Act: ask for both at once.
            List<String> keys = findKeys(aRequest(null, 30, true));

            // Assert: nothing is found.
            assertThat(keys).isEmpty();
        }

        @Test
        @DisplayName("Without a filter every fact of the organization is listed, one without versions included")
        void noFilter_returnsAllFacts() {
            // Arrange: facts that are proposed, ended and without a version.
            saveFactWithVersion(KEY_A, FactStatus.PROPOSED, TODAY);
            saveFactWithVersion(KEY_B, FactStatus.APPROVED, TODAY.minusDays(1));
            saveFact(KEY_C);

            // Act: ask without a filter.
            List<String> keys = findKeys(aRequest(null, null, null));

            // Assert: all three are found.
            assertThat(keys).containsExactly(KEY_A, KEY_B, KEY_C);
        }

        @Test
        @DisplayName("Facts of another organization never match, with or without filters")
        void otherOrganization_neverMatches() {
            // Arrange: only another organization has facts, which would match each filter.
            UUID otherOrganizationId = createOrganization().getId();
            saveVersion(saveFact(otherOrganizationId, KEY_A), 1, FactStatus.APPROVED, TODAY.plusDays(1));
            saveVersion(saveFact(otherOrganizationId, KEY_B), 1, FactStatus.APPROVED, TODAY.minusDays(1));

            // Act: ask without a filter and with each one.
            List<String> unfiltered = findKeys(aRequest(null, null, null));
            List<String> approved = findKeys(aRequest(FactStatus.APPROVED, null, null));
            List<String> endingSoon = findKeys(aRequest(null, 30, null));
            List<String> ended = findKeys(aRequest(null, null, true));

            // Assert: nothing is found.
            assertThat(unfiltered).isEmpty();
            assertThat(approved).isEmpty();
            assertThat(endingSoon).isEmpty();
            assertThat(ended).isEmpty();
        }
    }
}
