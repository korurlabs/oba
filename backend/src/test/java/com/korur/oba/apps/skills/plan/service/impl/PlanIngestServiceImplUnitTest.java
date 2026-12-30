package com.korur.oba.apps.skills.plan.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party
import jakarta.persistence.EntityManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.repository.PlanRepository;
import com.korur.oba.apps.skills.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.skills.release.service.RepositoryPackQueryService;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Closing the plans an ended session left undecided, through {@link PlanIngestServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
class PlanIngestServiceImplUnitTest {

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private SessionQueryService sessionQueryService;
    @Mock
    private RepositoryPackQueryService repositoryPackQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private EntityManager entityManager;

    private PlanIngestServiceImpl planIngestService;

    private final Session endedSession = Session.builder().id(UUID.randomUUID()).sessionId("session-1").ended(true)
            .build();

    @BeforeEach
    void setUp() {
        planIngestService = new PlanIngestServiceImpl(planRepository, planVersionRepository, sessionQueryService,
                repositoryPackQueryService, packQueryService, skillsUserQueryService, entityManager,
                new LoggingService());
    }

    /** An open plan whose latest version the ended session wrote. */
    private Plan anOpenPlanOfTheEndedSession() {
        return Plan.builder().id(UUID.randomUUID()).kind(PlanKind.SESSION).title("Add the plan gate")
                .latestSessionId(endedSession.getId()).reviewState(PlanReviewState.OPEN).latestVersionNumber(1)
                .build();
    }

    @Nested
    @DisplayName("Closing the plans an ended session left undecided")
    class CloseUndecidedPlans {

        @Test
        @DisplayName("Every plan the ended session left open is closed and stored")
        void openPlans_areClosedAndStored() {
            // Arrange
            // The session ended with two plans nobody decided; agent plans are left out of the lookup.
            Plan firstPlan = anOpenPlanOfTheEndedSession();
            Plan secondPlan = anOpenPlanOfTheEndedSession();
            when(planRepository.findWrittenLastBySessionInStateForUpdate(endedSession.getId(), PlanReviewState.OPEN,
                    PlanKind.AGENT)).thenReturn(List.of(firstPlan, secondPlan));

            // Act: Skills closes the session's undecided plans.
            planIngestService.closeUndecidedPlans(endedSession);

            // Assert: both plans are closed and stored, and keep their versions.
            assertEquals(PlanReviewState.CLOSED, firstPlan.getReviewState());
            assertEquals(PlanReviewState.CLOSED, secondPlan.getReviewState());
            assertEquals(1, firstPlan.getLatestVersionNumber());
            verify(planRepository).save(firstPlan);
            verify(planRepository).save(secondPlan);
        }

        @Test
        @DisplayName("A session that left no plan open changes nothing")
        void noOpenPlan_storesNothing() {
            // Arrange
            // Every plan of the session was decided before it ended.
            when(planRepository.findWrittenLastBySessionInStateForUpdate(endedSession.getId(), PlanReviewState.OPEN,
                    PlanKind.AGENT)).thenReturn(List.of());

            // Act: Skills closes the session's undecided plans.
            planIngestService.closeUndecidedPlans(endedSession);

            // Assert: no plan is stored.
            verify(planRepository, never()).save(any());
        }
    }
}
