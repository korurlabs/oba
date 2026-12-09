package com.korur.oba.apps.kazan.alertroute.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.constant.AlertRouteExceptionLogConstant;
import com.korur.oba.apps.kazan.alertroute.repository.AlertRouteRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

@ExtendWith(MockitoExtension.class)
class AlertRouteValidatorUnitTest {

    @Mock
    private AlertRouteRepository alertRouteRepository;

    @Mock
    private OrganizationQueryService organizationQueryService;

    @Mock
    private PlaybookQueryService playbookQueryService;

    @Mock
    private LoggingService loggingService;

    private AlertRouteValidator validator;

    @BeforeEach
    void setUp() {
        validator = new AlertRouteValidator(alertRouteRepository, organizationQueryService, playbookQueryService,
                loggingService);
    }

    @Nested
    @DisplayName("Checking the playbook an alert route names")
    class EnsurePlaybookUsable {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID playbookId = UUID.randomUUID();

        @Test
        @DisplayName("A route without a playbook passes without asking the playbook domain")
        void noPlaybook_passes() {
            // Act and Assert: nothing is refused and the playbook domain is not read.
            assertThatCode(() -> validator.ensurePlaybookUsable(organizationId, null)).doesNotThrowAnyException();
            verifyNoInteractions(playbookQueryService, loggingService);
        }

        @Test
        @DisplayName("A live playbook of the organization passes")
        void livePlaybook_passes() {
            // Arrange: the organization has the playbook live.
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId)))
                    .thenReturn(Map.of(playbookId, "KPBK-01"));

            // Act and Assert: nothing is refused.
            assertThatCode(() -> validator.ensurePlaybookUsable(organizationId, playbookId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A deleted or foreign playbook is refused with 422 naming it")
        void unknownPlaybook_throwsPlaybookNotFound() {
            // Arrange: the organization has no live playbook with the id.
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId))).thenReturn(Map.of());

            // Act and Assert: refused with KAZ_VAL_095 naming the playbook, and logged.
            assertThatThrownBy(() -> validator.ensurePlaybookUsable(organizationId, playbookId))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND.getCode());
                        assertThat(exception.getErrorValues()).containsEntry("playbookId", playbookId);
                    });
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AlertRouteExceptionLogConstant.ALERT_ROUTE_PLAYBOOK_NOT_FOUND), eq(playbookId),
                    eq(organizationId));
        }
    }

    @Nested
    class EnsureOrganizationIsActive {

        private final UUID organizationId = UUID.randomUUID();

        @Test
        void activeOrganization_doesNotThrowAndLogsNothing() {
            // Arrange
            when(organizationQueryService.getOrganizationEntityById(organizationId))
                    .thenReturn(Organization.builder().status(OrganizationStatus.ACTIVE).build());

            // Act & Assert
            assertThatCode(() -> validator.ensureOrganizationIsActive(organizationId)).doesNotThrowAnyException();
            verifyNoInteractions(loggingService, alertRouteRepository);
        }

        @Test
        void unknownOrganization_rethrowsNotFoundAndLogsError() {
            // Arrange
            NotFoundException notFound = new NotFoundException(ExceptionDomainOrganizationError.NOT_ORGANIZATION_FOUND);
            when(organizationQueryService.getOrganizationEntityById(organizationId)).thenThrow(notFound);

            // Act & Assert
            assertThatThrownBy(() -> validator.ensureOrganizationIsActive(organizationId)).isSameAs(notFound);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AlertRouteExceptionLogConstant.ORGANIZATION_NOT_FOUND), eq(organizationId));
        }

        @Test
        void disabledOrganization_throwsOrganizationDisabledAndLogsError() {
            // Arrange
            when(organizationQueryService.getOrganizationEntityById(organizationId))
                    .thenReturn(Organization.builder().status(OrganizationStatus.DISABLED).build());

            // Act & Assert
            assertThatThrownBy(() -> validator.ensureOrganizationIsActive(organizationId))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainOrganizationError.SEC_ORGANIZATION_DISABLED.getCode()));
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AlertRouteExceptionLogConstant.ORGANIZATION_DISABLED), eq(organizationId),
                    eq(OrganizationStatus.DISABLED));
        }
    }
}
