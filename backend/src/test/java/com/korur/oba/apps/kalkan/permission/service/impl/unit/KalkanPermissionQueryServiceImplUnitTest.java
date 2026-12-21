package com.korur.oba.apps.kalkan.permission.service.impl.unit;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.page.service.KalkanPageQueryService;
import com.korur.oba.apps.kalkan.permission.constant.service.KalkanPagePermissionServiceLogConstant;
import com.korur.oba.apps.kalkan.permission.mapper.KalkanPagePermissionMapper;
import com.korur.oba.apps.kalkan.permission.repository.KalkanPagePermissionRepository;
import com.korur.oba.apps.kalkan.permission.service.KalkanAccessQueryService;
import com.korur.oba.apps.kalkan.permission.service.impl.KalkanPermissionQueryServiceImpl;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KalkanPermissionQueryServiceImplUnitTest {

    @Mock
    private KalkanPagePermissionRepository kalkanPagePermissionRepository;
    @Mock
    private KalkanPageQueryService kalkanPageQueryService;
    @Mock
    private KalkanAccessQueryService kalkanAccessQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private AppAccessQueryService appAccessQueryService;
    @Mock
    private KalkanPagePermissionMapper kalkanPagePermissionMapper;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private KalkanPermissionQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID rootId = UUID.randomUUID();

    @Nested
    @DisplayName("find the active grantees of a root page")
    class FindActiveGrantees {

        @Test
        @DisplayName("Empty candidates read nothing")
        void emptyCandidates_returnsEmptyWithoutAnyRead() {
            // Act
            Set<UUID> grantees = service.findActiveGrantees(organizationId, rootId, List.of());

            // Assert
            assertTrue(grantees.isEmpty());
            verifyNoInteractions(kalkanPagePermissionRepository);
            verifyNoInteractions(appAccessQueryService);
        }

        @Test
        @DisplayName("Null candidates read nothing")
        void nullCandidates_returnsEmptyWithoutAnyRead() {
            // Act
            Set<UUID> grantees = service.findActiveGrantees(organizationId, rootId, null);

            // Assert
            assertTrue(grantees.isEmpty());
            verifyNoInteractions(kalkanPagePermissionRepository);
            verifyNoInteractions(appAccessQueryService);
        }

        @Test
        @DisplayName("A missing root reads nothing")
        void nullRoot_returnsEmptyWithoutAnyRead() {
            // Arrange
            List<UUID> candidates = List.of(UUID.randomUUID());

            // Act
            Set<UUID> grantees = service.findActiveGrantees(organizationId, null, candidates);

            // Assert
            assertTrue(grantees.isEmpty());
            verifyNoInteractions(kalkanPagePermissionRepository);
            verifyNoInteractions(appAccessQueryService);
        }

        @Test
        @DisplayName("Without a grantee there is nobody whose Kalkan access needs checking")
        void noGranteeFromTheRepository_skipsTheAppAccessCheck() {
            // Arrange
            List<UUID> candidates = List.of(UUID.randomUUID());
            when(kalkanPagePermissionRepository.findActiveGranteeIds(organizationId, rootId, candidates))
                    .thenReturn(List.of());

            // Act
            Set<UUID> grantees = service.findActiveGrantees(organizationId, rootId, candidates);

            // Assert
            assertTrue(grantees.isEmpty());
            verify(appAccessQueryService, never()).findUserIdsWithAppAccess(any(), any(), any());
        }

        @Test
        @DisplayName("Grantees are checked for Kalkan access in the same organization")
        void grantees_arePassedWithTheOrganizationAndKalkan() {
            // Arrange
            UUID granteeId = UUID.randomUUID();
            List<UUID> candidates = List.of(granteeId, UUID.randomUUID());
            when(kalkanPagePermissionRepository.findActiveGranteeIds(organizationId, rootId, candidates))
                    .thenReturn(List.of(granteeId));
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KALKAN, Set.of(granteeId)))
                    .thenReturn(Set.of(granteeId));

            // Act
            Set<UUID> grantees = service.findActiveGrantees(organizationId, rootId, candidates);

            // Assert
            assertEquals(Set.of(granteeId), grantees);
            verify(appAccessQueryService).findUserIdsWithAppAccess(organizationId, App.KALKAN, Set.of(granteeId));
        }

        @Test
        @DisplayName("A granted active MEMBER without Kalkan app access is excluded")
        void granteeMissingFromTheAppAccessAnswer_isExcluded() {
            // Arrange
            UUID withAccessId = UUID.randomUUID();
            UUID revokedId = UUID.randomUUID();
            List<UUID> candidates = List.of(withAccessId, revokedId);
            when(kalkanPagePermissionRepository.findActiveGranteeIds(organizationId, rootId, candidates))
                    .thenReturn(List.of(withAccessId, revokedId));
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KALKAN), any()))
                    .thenReturn(new HashSet<>(List.of(withAccessId)));

            // Act
            Set<UUID> grantees = service.findActiveGrantees(organizationId, rootId, candidates);

            // Assert
            assertEquals(Set.of(withAccessId), grantees);
        }

        @Test
        @DisplayName("The lookup is recorded at its start and end with the number of readers")
        void lookup_observesTheStartAndTheEnd() {
            // Arrange
            UUID granteeId = UUID.randomUUID();
            List<UUID> candidates = List.of(granteeId);
            when(kalkanPagePermissionRepository.findActiveGranteeIds(organizationId, rootId, candidates))
                    .thenReturn(List.of(granteeId));
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KALKAN), any()))
                    .thenReturn(Set.of(granteeId));

            // Act
            service.findActiveGrantees(organizationId, rootId, candidates);

            // Assert
            verify(loggingService).observe(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(KalkanPagePermissionServiceLogConstant.GRANTEES_FINDING), eq(rootId), eq(organizationId));
            verify(loggingService).observe(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(KalkanPagePermissionServiceLogConstant.GRANTEES_FOUND), eq(rootId), eq(organizationId),
                    eq(1));
        }
    }
}
