package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDrillObjective;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillObjectiveResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDrillType;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDrillMapperImpl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDrillRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.CompliancePlaybookQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceDrillValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Purpose:
 * Pins how drills are read: a drill is overdue only when its due day lies before today in UTC, the risk and playbook
 * keys come from their own registers, an objective whose control was deleted shows no key, and other features get
 * the keys of the drills that use a risk or playbook in number order.
 *
 * Bigger picture:
 * The overdue flag drives the drill list and the reminders; a key shown for a foreign risk would leak another
 * organization's register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading compliance drills")
class ComplianceDrillQueryServiceImplUnitTest {

    // Today in UTC for every test.
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The risk and playbook the drills name.
    private final UUID riskId = UUID.randomUUID();
    private final UUID playbookId = UUID.randomUUID();

    // Answers the drill reads.
    @Mock
    private ComplianceDrillRepository drillRepository;

    // Answers the risk keys.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Answers the control keys.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Answers the playbook keys.
    @Mock
    private CompliancePlaybookQueryService playbookQueryService;

    // Finds the drill of the organization.
    @Mock
    private ComplianceDrillValidator drillValidator;

    // Answers the names of the assignee, reviewer and editor.
    @Mock
    private ComplianceUserLookup userLookup;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private ComplianceDrillQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);
        service = new ComplianceDrillQueryServiceImpl(drillRepository, riskRepository, controlRepository,
                playbookQueryService, new ComplianceDrillMapperImpl(), drillValidator, userLookup,
                new SortResolver(loggingService), clock, loggingService);
    }

    private ComplianceDrill aDrill(String key, LocalDate nextDueOn, List<ComplianceDrillObjective> objectives) {
        return ComplianceDrill.builder().id(UUID.randomUUID()).organizationId(organizationId).key(key).number(1)
                .title("Restore").type(ComplianceDrillType.BACKUP_RESTORE).riskId(riskId).playbookId(playbookId)
                .objectives(objectives).assigneeId(UUID.randomUUID()).reviewerId(UUID.randomUUID())
                .nextDueOn(nextDueOn).build();
    }

    private void theRiskAndPlaybookKeysAre(String riskKey, String playbookKey) {
        when(riskRepository.findAllById(anyCollection())).thenReturn(List.of(
                ComplianceRisk.builder().id(riskId).organizationId(organizationId).key(riskKey).build()));
        when(playbookQueryService.getKeysByIds(eq(organizationId), anyCollection()))
                .thenReturn(Map.of(playbookId, playbookKey));
    }

    @Nested
    @DisplayName("Listing the drills")
    class ListDrills {

        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("Only a drill due before today is overdue; one due today or without a day is not")
        void dueBeforeToday_isOverdue() {
            // Arrange: drills due yesterday, today and without a due day.
            List<ComplianceDrillObjective> objectives = List.of();
            ComplianceDrill late = aDrill("KDRL-01", TODAY.minusDays(1), objectives);
            ComplianceDrill dueToday = aDrill("KDRL-02", TODAY, objectives);
            ComplianceDrill unscheduled = aDrill("KDRL-03", null, objectives);
            when(drillRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(late, dueToday, unscheduled));
            theRiskAndPlaybookKeysAre("KRSK-04", "KPBK-02");

            // Act: a member lists the drills.
            List<ComplianceDrillListResponse> drills = service.listDrills(organizationId,
                    new ComplianceDrillQueryRequest());

            // Assert: the order is kept, only the first is overdue and each carries the keys.
            assertThat(drills).extracting(ComplianceDrillListResponse::key)
                    .containsExactly("KDRL-01", "KDRL-02", "KDRL-03");
            assertThat(drills).extracting(ComplianceDrillListResponse::overdue).containsExactly(true, false, false);
            assertThat(drills.get(0).riskKey()).isEqualTo("KRSK-04");
            assertThat(drills.get(0).playbookKey()).isEqualTo("KPBK-02");
        }

        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("A risk of another organization shows no key")
        void foreignRisk_showsNoKey() {
            // Arrange: the risk read back belongs to another organization.
            ComplianceDrill drill = aDrill("KDRL-01", null, List.of());
            when(drillRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(drill));
            when(riskRepository.findAllById(anyCollection())).thenReturn(List.of(
                    ComplianceRisk.builder().id(riskId).organizationId(UUID.randomUUID()).key("KRSK-09").build()));
            when(playbookQueryService.getKeysByIds(eq(organizationId), anyCollection())).thenReturn(Map.of());

            // Act: a member lists the drills.
            List<ComplianceDrillListResponse> drills = service.listDrills(organizationId,
                    new ComplianceDrillQueryRequest());

            // Assert: neither key is shown.
            assertThat(drills.get(0).riskKey()).isNull();
            assertThat(drills.get(0).playbookKey()).isNull();
        }
    }

    @Nested
    @DisplayName("Building the drill detail")
    class ToDetailResponse {

        @Test
        @DisplayName("Objectives keep their order and an objective whose control is gone shows no key")
        void deletedControl_showsNoKey() {
            // Arrange: two objectives, of which only the first control still exists.
            UUID liveControlId = UUID.randomUUID();
            UUID deletedControlId = UUID.randomUUID();
            ComplianceDrill drill = aDrill("KDRL-01", TODAY.minusDays(3), List.of(
                    new ComplianceDrillObjective("Restore", liveControlId),
                    new ComplianceDrillObjective("Verify", deletedControlId)));
            theRiskAndPlaybookKeysAre("KRSK-04", "KPBK-02");
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(ComplianceControl.builder().id(liveControlId).key("ISMS-07").build()));
            User assignee = User.builder().id(drill.getAssigneeId())
                    .profile(UserProfile.builder().firstName("Ajan").build()).build();
            // The lookup answers a mutable map, which a null editor ID may be looked up in.
            Map<UUID, User> people = new HashMap<>();
            people.put(drill.getAssigneeId(), assignee);
            when(userLookup.usersByIds(anyCollection())).thenReturn(people);

            // Act: the detail is built.
            ComplianceDrillDetailResponse detail = service.toDetailResponse(drill);

            // Assert: the objectives, the keys, the overdue flag and the assignee name are shown.
            assertThat(detail.objectives()).containsExactly(
                    new ComplianceDrillObjectiveResponse("Restore", liveControlId, "ISMS-07"),
                    new ComplianceDrillObjectiveResponse("Verify", deletedControlId, null));
            assertThat(detail.riskKey()).isEqualTo("KRSK-04");
            assertThat(detail.playbookKey()).isEqualTo("KPBK-02");
            assertThat(detail.overdue()).isTrue();
            assertThat(detail.assigneeFirstName()).isEqualTo("Ajan");
            assertThat(detail.reviewerFirstName()).isNull();
        }
    }

    @Nested
    @DisplayName("Naming the drills that use a playbook")
    class GetKeysByPlaybookId {

        @Test
        @DisplayName("The keys come back in number order")
        void drillsUsingThePlaybook_areNamedInOrder() {
            // Arrange: two live drills exercise the playbook.
            when(drillRepository.findByOrganizationIdAndPlaybookIdOrderByNumberAsc(organizationId, playbookId))
                    .thenReturn(List.of(aDrill("KDRL-01", null, List.of()), aDrill("KDRL-04", null, List.of())));

            // Act: the playbook delete asks which drills use it.
            List<String> keys = service.getKeysByPlaybookId(organizationId, playbookId);

            // Assert: both keys come back in order.
            assertThat(keys).containsExactly("KDRL-01", "KDRL-04");
        }
    }

    @Nested
    @DisplayName("Naming the drills that test a risk")
    class GetKeysByRiskId {

        @Test
        @DisplayName("A risk no drill tests gets an empty answer")
        void untestedRisk_getsNoKeys() {
            // Arrange: no live drill tests the risk.
            when(drillRepository.findByOrganizationIdAndRiskIdOrderByNumberAsc(organizationId, riskId))
                    .thenReturn(List.of());

            // Act: the risk delete asks which drills test it.
            List<String> keys = service.getKeysByRiskId(organizationId, riskId);

            // Assert: no key comes back.
            assertThat(keys).isEmpty();
        }
    }
}
