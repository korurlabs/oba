package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScore;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceScoreMapperImpl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreTrendService;

@ExtendWith(MockitoExtension.class)
class ComplianceScoreQueryServiceImplUnitTest {

    private static final Instant CALCULATED_AT = Instant.parse("2026-11-25T10:00:00Z");

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private ComplianceScoreRepository complianceScoreRepository;

    @Mock
    private ComplianceControlRepository controlRepository;

    @Mock
    private ComplianceScoreTrendService complianceScoreTrendService;

    private ComplianceScoreQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceScoreQueryServiceImpl(complianceScoreRepository, controlRepository,
                new ComplianceScoreCalculateServiceImpl(), complianceScoreTrendService, new ComplianceScoreMapperImpl());
    }

    private static ComplianceControl control(int weight, ComplianceControlOutcome outcome,
                                         ComplianceControlCategory category) {
        return ComplianceControl.builder().weight(weight).outcome(outcome).category(category).build();
    }

    @Test
    void getCurrent_noScoreRow_returnsTheNotYetScoredShapeWithoutReadingControls() {
        when(complianceScoreRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

        ComplianceScoreResponse response = service.getCurrent(organizationId);

        assertThat(response).isEqualTo(new ComplianceScoreResponse(0, ComplianceScoreLevel.UNKNOWN, Map.of(), 0, null));
        verify(controlRepository, never()).findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId);
    }

    @Test
    void getCurrent_scoredRow_takesScoreFromTheRowAndComputesTheBreakdownFromTheControls() {
        ComplianceScore row = ComplianceScore.builder().organizationId(organizationId).scorePercentage(67)
                .scoreLevel(ComplianceScoreLevel.LOW).lastCalculatedAt(CALCULATED_AT).build();
        when(complianceScoreRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(row));
        when(controlRepository.findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId))
                .thenReturn(List.of(
                        control(1, ComplianceControlOutcome.PASS, ComplianceControlCategory.IDENTITY),
                        control(1, ComplianceControlOutcome.PARTIAL, ComplianceControlCategory.DEVICES),
                        control(1, ComplianceControlOutcome.PASS, null),
                        control(5, ComplianceControlOutcome.NOT_APPLICABLE, ComplianceControlCategory.DATA)));

        ComplianceScoreResponse response = service.getCurrent(organizationId);

        assertThat(response.scorePercentage()).isEqualTo(67);
        assertThat(response.scoreLevel()).isEqualTo(ComplianceScoreLevel.LOW);
        assertThat(response.breakdownByCategory()).containsExactly(Map.entry("IDENTITY", 100),
                Map.entry("DEVICES", 50));
        assertThat(response.scorableControlCount()).isEqualTo(3);
        assertThat(response.lastCalculatedAt()).isEqualTo(CALCULATED_AT);
    }
}
