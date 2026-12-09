package com.korur.oba.apps.kazan.alertroute.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.dto.projection.AlertRouteBoardProjection;
import com.korur.oba.apps.kazan.alertroute.dto.projection.AlertRouteListProjection;
import com.korur.oba.apps.kazan.alertroute.dto.request.AlertRouteCreateRequest;
import com.korur.oba.apps.kazan.alertroute.dto.request.AlertRouteUpdateRequest;
import com.korur.oba.apps.kazan.alertroute.dto.response.AlertRouteResponse;
import com.korur.oba.apps.kazan.alertroute.entity.AlertRoute;
import com.korur.oba.apps.kazan.alertroute.mapper.AlertRouteMapper;
import com.korur.oba.apps.kazan.alertroute.repository.AlertRouteRepository;
import com.korur.oba.apps.kazan.alertroute.validator.AlertRouteValidator;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

@ExtendWith(MockitoExtension.class)
class AlertRouteServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private AlertRouteRepository alertRouteRepository;

    @Mock
    private AlertRouteMapper alertRouteMapper;

    @Mock
    private BoardAccessService boardAccessService;

    @Mock
    private LoggingService loggingService;

    @Mock
    private OrganizationQueryService organizationQueryService;

    @Mock
    private PlaybookQueryService playbookQueryService;

    private AlertRouteServiceImpl service;
    private User user;
    private Board board;

    @BeforeEach
    void setUp() {
        // The real validator runs over the mocked repository, so the error codes are the production ones.
        AlertRouteValidator validator = new AlertRouteValidator(alertRouteRepository, organizationQueryService,
                playbookQueryService, loggingService);
        service = new AlertRouteServiceImpl(alertRouteRepository, alertRouteMapper, validator, boardAccessService,
                loggingService);
        user = User.builder().build();
        user.setId(UUID.randomUUID());
        board = Board.builder().build();
        board.setId(UUID.randomUUID());
    }

    private AlertRoute route(String systemKey, boolean isDefault) {
        AlertRoute route = AlertRoute.builder().systemKey(systemKey).isDefault(isDefault).board(board).build();
        route.setId(UUID.randomUUID());
        return route;
    }

    private static AlertRouteResponse response() {
        return new AlertRouteResponse(UUID.randomUUID(), "kagi", UUID.randomUUID(), "Kagi", "KAG", null, false, null, null, null, null);
    }

    private static AlertRouteListProjection listed(UUID routeId, boolean isDefault) {
        AlertRouteListProjection row = mock(AlertRouteListProjection.class);
        lenient().when(row.getId()).thenReturn(routeId);
        lenient().when(row.getSystemKey()).thenReturn("kagi");
        lenient().when(row.getIsDefault()).thenReturn(isDefault);
        return row;
    }

    private void stubCreatedRow(AlertRoute entity, AlertRouteResponse response) {
        AlertRouteListProjection row = listed(entity.getId(), Boolean.TRUE.equals(entity.getIsDefault()));
        when(alertRouteRepository.findWithBoardById(organizationId, entity.getId())).thenReturn(Optional.of(row));
        when(alertRouteMapper.toResponse(row)).thenReturn(response);
    }

    private void stubLivePlaybook(UUID playbookId) {
        when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId)))
                .thenReturn(Map.of(playbookId, "KPBK-01"));
    }

    private void stubBoardAccess() {
        when(boardAccessService.verifyBoardAccess(organizationId, board.getId(), user.getId(), BoardMemberRole.MEMBER))
                .thenReturn(board);
    }

    @Nested
    class CreateAlertRoute {

        @Test
        void duplicateSystem_throwsConflictAndSavesNothing() {
            stubBoardAccess();
            when(alertRouteRepository.existsByOrganizationIdAndSystemKey(organizationId, "kagi")).thenReturn(true);

            assertThatThrownBy(() -> service.createAlertRoute(user,
                    organizationId,
                    new AlertRouteCreateRequest("kagi", board.getId(), false, null)))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.STA_ALERT_ROUTE_SYSTEM_DUPLICATE.getCode()));

            verify(alertRouteRepository, never()).saveAndFlush(any());
            verify(alertRouteRepository, never()).clearDefault(organizationId);
        }

        @Test
        void boardWithoutMembership_throwsBoardMemberNotFoundAndSavesNothing() {
            when(boardAccessService.verifyBoardAccess(organizationId, board.getId(), user.getId(), BoardMemberRole.MEMBER))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_MEMBER_FOUND, Map.of()));

            assertThatThrownBy(() -> service.createAlertRoute(user,
                    organizationId,
                    new AlertRouteCreateRequest("kagi", board.getId(), false, null)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_NOT_002"));

            verify(alertRouteRepository, never()).saveAndFlush(any());
        }

        @Test
        void defaultRoute_clearsPreviousDefaultBeforeSaving() {
            stubBoardAccess();
            AlertRouteCreateRequest request = new AlertRouteCreateRequest("kagi", board.getId(), true, null);
            AlertRoute entity = route("kagi", false);
            AlertRouteResponse expected = response();
            when(alertRouteRepository.existsByOrganizationIdAndSystemKey(organizationId, "kagi")).thenReturn(false);
            when(alertRouteMapper.toEntity(request)).thenReturn(entity);
            when(alertRouteRepository.saveAndFlush(entity)).thenReturn(entity);
            stubCreatedRow(entity, expected);

            AlertRouteResponse result = service.createAlertRoute(user, organizationId, request);

            assertThat(result).isSameAs(expected);
            assertThat(entity.getIsDefault()).isTrue();
            assertThat(entity.getBoard()).isSameAs(board);
            InOrder order = inOrder(alertRouteRepository);
            order.verify(alertRouteRepository).clearDefault(organizationId);
            order.verify(alertRouteRepository).saveAndFlush(entity);
        }

        @Test
        void nullIsDefault_savesNonDefaultWithoutClearing() {
            stubBoardAccess();
            AlertRouteCreateRequest request = new AlertRouteCreateRequest("kagi", board.getId(), null, null);
            AlertRoute entity = route("kagi", true);
            when(alertRouteRepository.existsByOrganizationIdAndSystemKey(organizationId, "kagi")).thenReturn(false);
            when(alertRouteMapper.toEntity(request)).thenReturn(entity);
            when(alertRouteRepository.saveAndFlush(entity)).thenReturn(entity);
            stubCreatedRow(entity, response());

            service.createAlertRoute(user, organizationId, request);

            assertThat(entity.getIsDefault()).isFalse();
            verify(alertRouteRepository, never()).clearDefault(organizationId);
        }

        @Test
        void validRequest_setsHeaderOrganizationOnTheRoute() {
            stubBoardAccess();
            AlertRouteCreateRequest request = new AlertRouteCreateRequest("kagi", board.getId(), false, null);
            AlertRoute entity = route("kagi", false);
            when(alertRouteRepository.existsByOrganizationIdAndSystemKey(organizationId, "kagi")).thenReturn(false);
            when(alertRouteMapper.toEntity(request)).thenReturn(entity);
            when(alertRouteRepository.saveAndFlush(entity)).thenReturn(entity);
            stubCreatedRow(entity, response());

            service.createAlertRoute(user, organizationId, request);

            assertThat(entity.getOrganizationId()).isEqualTo(organizationId);
        }

        @Test
        void systemKeyMappedByAnotherOrganization_isAcceptedForThisOne() {
            stubBoardAccess();
            UUID otherOrganizationId = UUID.randomUUID();
            AlertRouteCreateRequest request = new AlertRouteCreateRequest("api", board.getId(), false, null);
            AlertRoute entity = route("api", false);
            lenient().when(alertRouteRepository.existsByOrganizationIdAndSystemKey(otherOrganizationId, "api"))
                    .thenReturn(true);
            when(alertRouteRepository.existsByOrganizationIdAndSystemKey(organizationId, "api")).thenReturn(false);
            when(alertRouteMapper.toEntity(request)).thenReturn(entity);
            when(alertRouteRepository.saveAndFlush(entity)).thenReturn(entity);
            stubCreatedRow(entity, response());

            service.createAlertRoute(user, organizationId, request);

            verify(alertRouteRepository).saveAndFlush(entity);
        }

        @Test
        void boardOfAnotherOrganization_throwsBoardNotFoundAndSavesNothing() {
            when(boardAccessService.verifyBoardAccess(organizationId, board.getId(), user.getId(),
                    BoardMemberRole.MEMBER))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND, Map.of()));

            assertThatThrownBy(() -> service.createAlertRoute(user, organizationId,
                    new AlertRouteCreateRequest("kagi", board.getId(), false, null)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_NOT_001"));

            verify(alertRouteRepository, never()).saveAndFlush(any());
            verify(alertRouteRepository, never()).clearDefault(any());
        }

        @Test
        void defaultRoute_clearsOnlyTheHeaderOrganizationsDefault() {
            stubBoardAccess();
            AlertRouteCreateRequest request = new AlertRouteCreateRequest("kagi", board.getId(), true, null);
            AlertRoute entity = route("kagi", false);
            when(alertRouteRepository.existsByOrganizationIdAndSystemKey(organizationId, "kagi")).thenReturn(false);
            when(alertRouteMapper.toEntity(request)).thenReturn(entity);
            when(alertRouteRepository.saveAndFlush(entity)).thenReturn(entity);
            stubCreatedRow(entity, response());

            service.createAlertRoute(user, organizationId, request);

            verify(alertRouteRepository).clearDefault(organizationId);
            verify(alertRouteRepository, never()).clearDefault(
                    org.mockito.ArgumentMatchers.argThat((UUID id) -> !organizationId.equals(id)));
        }
    }

    @Nested
    @DisplayName("Create an alert route")
    class CreateAlertRouteWithPlaybook {

        @Test
        @DisplayName("A route may name a live playbook of the organization, kept on the saved route")
        void livePlaybook_savesTheRouteWithIt() {
            // Arrange: a live playbook and a request naming it.
            stubBoardAccess();
            UUID playbookId = UUID.randomUUID();
            stubLivePlaybook(playbookId);
            AlertRouteCreateRequest request = new AlertRouteCreateRequest("kagi", board.getId(), false, playbookId);
            AlertRoute entity = route("kagi", false);
            entity.setPlaybookId(playbookId);
            AlertRouteResponse expected = response();
            when(alertRouteRepository.existsByOrganizationIdAndSystemKey(organizationId, "kagi")).thenReturn(false);
            when(alertRouteMapper.toEntity(request)).thenReturn(entity);
            when(alertRouteRepository.saveAndFlush(entity)).thenReturn(entity);
            stubCreatedRow(entity, expected);

            // Act: create the route.
            AlertRouteResponse result = service.createAlertRoute(user, organizationId, request);

            // Assert: the saved route names the playbook and the answer is the re-read row.
            assertThat(result).isSameAs(expected);
            verify(alertRouteRepository).saveAndFlush(entity);
            assertThat(entity.getPlaybookId()).isEqualTo(playbookId);
        }

        @Test
        @DisplayName("A route naming a playbook that is no live playbook of the organization is refused")
        void unknownPlaybook_throwsPlaybookNotFoundAndSavesNothing() {
            // Arrange: the playbook domain knows no such live playbook.
            stubBoardAccess();
            UUID playbookId = UUID.randomUUID();
            when(alertRouteRepository.existsByOrganizationIdAndSystemKey(organizationId, "kagi")).thenReturn(false);
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId))).thenReturn(Map.of());

            // Act and Assert: the create is refused with 095 naming the playbook, and nothing is saved.
            assertThatThrownBy(() -> service.createAlertRoute(user, organizationId,
                    new AlertRouteCreateRequest("kagi", board.getId(), false, playbookId)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND.getCode());
                        assertThat(exception.getErrorValues()).containsEntry("playbookId", playbookId);
                    });
            verify(alertRouteRepository, never()).saveAndFlush(any());
            verify(alertRouteRepository, never()).clearDefault(any());
        }
    }

    @Nested
    @DisplayName("Update an alert route")
    class UpdateAlertRouteWithPlaybook {

        @Test
        @DisplayName("An update naming a live playbook writes it on the route")
        void livePlaybook_writesIt() {
            // Arrange: an existing route and a live playbook.
            stubBoardAccess();
            UUID routeId = UUID.randomUUID();
            UUID playbookId = UUID.randomUUID();
            stubLivePlaybook(playbookId);
            AlertRouteListProjection existing = listed(routeId, false);
            when(alertRouteRepository.findWithBoardById(organizationId, routeId)).thenReturn(Optional.of(existing));
            when(alertRouteMapper.toResponse(existing)).thenReturn(response());

            // Act: point the route at the playbook.
            service.updateAlertRoute(user, organizationId, routeId,
                    new AlertRouteUpdateRequest(board.getId(), false, playbookId));

            // Assert: the playbook is written with the route.
            verify(alertRouteRepository).updateRouteById(organizationId, routeId, board.getId(), false, playbookId);
        }

        @Test
        @DisplayName("An update without a playbook clears the route's playbook without asking the playbook domain")
        void nullPlaybook_clearsIt() {
            // Arrange: an existing route.
            stubBoardAccess();
            UUID routeId = UUID.randomUUID();
            AlertRouteListProjection existing = listed(routeId, false);
            when(alertRouteRepository.findWithBoardById(organizationId, routeId)).thenReturn(Optional.of(existing));
            when(alertRouteMapper.toResponse(existing)).thenReturn(response());

            // Act: update without a playbook.
            service.updateAlertRoute(user, organizationId, routeId,
                    new AlertRouteUpdateRequest(board.getId(), false, null));

            // Assert: the playbook is cleared and the playbook domain is not read.
            verify(alertRouteRepository).updateRouteById(organizationId, routeId, board.getId(), false, null);
            verifyNoInteractions(playbookQueryService);
        }

        @Test
        @DisplayName("An update naming a deleted or foreign playbook is refused and changes nothing")
        void unknownPlaybook_throwsPlaybookNotFoundAndUpdatesNothing() {
            // Arrange: an existing route and a playbook the organization does not have live.
            stubBoardAccess();
            UUID routeId = UUID.randomUUID();
            UUID playbookId = UUID.randomUUID();
            AlertRouteListProjection existing = listed(routeId, false);
            when(alertRouteRepository.findWithBoardById(organizationId, routeId)).thenReturn(Optional.of(existing));
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId))).thenReturn(Map.of());

            // Act and Assert: the update is refused with 095 and nothing is written.
            assertThatThrownBy(() -> service.updateAlertRoute(user, organizationId, routeId,
                    new AlertRouteUpdateRequest(board.getId(), true, playbookId)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_VAL_095"));
            verify(alertRouteRepository, never()).updateRouteById(any(), any(), any(), anyBoolean(), any());
            verify(alertRouteRepository, never()).clearDefault(any());
        }
    }

    @Nested
    class UpdateAlertRoute {

        @Test
        void routeOfAnotherOrganization_throwsAlertRouteNotFoundAndChangesNothing() {
            UUID routeId = UUID.randomUUID();
            UUID otherOrganizationId = UUID.randomUUID();
            AlertRouteListProjection foreign = listed(routeId, false);
            lenient().when(alertRouteRepository.findWithBoardById(otherOrganizationId, routeId))
                    .thenReturn(Optional.of(foreign));
            when(alertRouteRepository.findWithBoardById(organizationId, routeId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateAlertRoute(user, organizationId, routeId,
                    new AlertRouteUpdateRequest(board.getId(), true, null)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_NOT_012"));

            verify(alertRouteRepository, never()).updateRouteById(any(), any(), any(), anyBoolean(), any());
            verify(alertRouteRepository, never()).clearDefault(any());
        }

        @Test
        void targetBoardOfAnotherOrganization_throwsBoardNotFoundAndUpdatesNothing() {
            UUID routeId = UUID.randomUUID();
            AlertRouteListProjection existing = listed(routeId, false);
            when(alertRouteRepository.findWithBoardById(organizationId, routeId))
                    .thenReturn(Optional.of(existing));
            when(boardAccessService.verifyBoardAccess(organizationId, board.getId(), user.getId(),
                    BoardMemberRole.MEMBER))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND, Map.of()));

            assertThatThrownBy(() -> service.updateAlertRoute(user, organizationId, routeId,
                    new AlertRouteUpdateRequest(board.getId(), true, null)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_NOT_001"));

            verify(alertRouteRepository, never()).updateRouteById(any(), any(), any(), anyBoolean(), any());
            verify(alertRouteRepository, never()).clearDefault(any());
        }

        @Test
        void unknownRoute_throwsAlertRouteNotFound() {
            UUID routeId = UUID.randomUUID();
            when(alertRouteRepository.findWithBoardById(organizationId, routeId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateAlertRoute(user, organizationId, routeId,
                    new AlertRouteUpdateRequest(board.getId(), true, null)))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_NOT_012"));

            verify(alertRouteRepository, never()).updateRouteById(eq(organizationId), any(), any(), anyBoolean(), any());
        }

        @Test
        void routeBecomesDefault_clearsPreviousDefaultBeforeUpdating() {
            stubBoardAccess();
            UUID routeId = UUID.randomUUID();
            AlertRouteListProjection existing = listed(routeId, false);
            AlertRouteListProjection updated = listed(routeId, true);
            AlertRouteResponse expected = response();
            when(alertRouteRepository.findWithBoardById(organizationId, routeId))
                    .thenReturn(Optional.of(existing), Optional.of(updated));
            when(alertRouteMapper.toResponse(updated)).thenReturn(expected);

            AlertRouteResponse result = service.updateAlertRoute(user, organizationId, routeId,
                    new AlertRouteUpdateRequest(board.getId(), true, null));

            assertThat(result).isSameAs(expected);
            InOrder order = inOrder(alertRouteRepository);
            order.verify(alertRouteRepository).clearDefault(organizationId);
            order.verify(alertRouteRepository).updateRouteById(organizationId, routeId, board.getId(), true, null);
        }

        @Test
        void routeAlreadyDefault_doesNotClear() {
            stubBoardAccess();
            UUID routeId = UUID.randomUUID();
            AlertRouteListProjection existing = listed(routeId, true);
            when(alertRouteRepository.findWithBoardById(organizationId, routeId)).thenReturn(Optional.of(existing));
            when(alertRouteMapper.toResponse(existing)).thenReturn(response());

            service.updateAlertRoute(user, organizationId, routeId, new AlertRouteUpdateRequest(board.getId(), true, null));

            verify(alertRouteRepository).updateRouteById(organizationId, routeId, board.getId(), true, null);
            verify(alertRouteRepository, never()).clearDefault(organizationId);
        }

        @Test
        void defaultFlagRemoved_updatesNonDefaultWithoutClearing() {
            stubBoardAccess();
            UUID routeId = UUID.randomUUID();
            AlertRouteListProjection existing = listed(routeId, true);
            when(alertRouteRepository.findWithBoardById(organizationId, routeId)).thenReturn(Optional.of(existing));
            when(alertRouteMapper.toResponse(existing)).thenReturn(response());

            service.updateAlertRoute(user, organizationId, routeId, new AlertRouteUpdateRequest(board.getId(), false, null));

            verify(alertRouteRepository).updateRouteById(organizationId, routeId, board.getId(), false, null);
            verify(alertRouteRepository, never()).clearDefault(organizationId);
        }

        @Test
        void routeExists_updatesWithoutLoadingTheEntity() {
            stubBoardAccess();
            UUID routeId = UUID.randomUUID();
            AlertRouteListProjection existing = listed(routeId, false);
            when(alertRouteRepository.findWithBoardById(organizationId, routeId)).thenReturn(Optional.of(existing));
            when(alertRouteMapper.toResponse(existing)).thenReturn(response());

            service.updateAlertRoute(user, organizationId, routeId, new AlertRouteUpdateRequest(board.getId(), false, null));

            verify(alertRouteRepository, never()).findById(any());
            verify(alertRouteRepository, never()).saveAndFlush(any());
        }

        @Test
        void boardWithoutMembership_throwsBoardMemberNotFoundAndUpdatesNothing() {
            UUID routeId = UUID.randomUUID();
            AlertRouteListProjection existing = listed(routeId, false);
            when(alertRouteRepository.findWithBoardById(organizationId, routeId)).thenReturn(Optional.of(existing));
            when(boardAccessService.verifyBoardAccess(eq(organizationId), any(), eq(user.getId()), eq(BoardMemberRole.MEMBER)))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_MEMBER_FOUND, Map.of()));

            assertThatThrownBy(() -> service.updateAlertRoute(user, organizationId, routeId,
                    new AlertRouteUpdateRequest(UUID.randomUUID(), true, null)))
                    .isInstanceOf(NotFoundException.class);

            verify(alertRouteRepository, never()).updateRouteById(eq(organizationId), any(), any(), anyBoolean(), any());
            verify(alertRouteRepository, never()).clearDefault(organizationId);
        }
    }

    @Nested
    class DeleteAlertRoute {

        @Test
        void routeOfAnotherOrganization_throwsAlertRouteNotFoundAndDeletesNothing() {
            UUID routeId = UUID.randomUUID();
            UUID otherOrganizationId = UUID.randomUUID();
            AlertRouteBoardProjection foreign = mock(AlertRouteBoardProjection.class);
            lenient().when(alertRouteRepository.findBoardRouteById(otherOrganizationId, routeId))
                    .thenReturn(Optional.of(foreign));
            when(alertRouteRepository.findBoardRouteById(organizationId, routeId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.deleteAlertRoute(organizationId, routeId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_NOT_012"));

            verify(alertRouteRepository, never()).deleteRouteById(any(), any());
        }

        @Test
        void unknownRoute_throwsAlertRouteNotFound() {
            UUID routeId = UUID.randomUUID();
            when(alertRouteRepository.findBoardRouteById(organizationId, routeId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.deleteAlertRoute(organizationId, routeId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAZ_NOT_012"));

            verify(alertRouteRepository, never()).deleteRouteById(eq(organizationId), any());
        }

        @Test
        void routeExists_deletesItWithoutLoadingTheBoard() {
            UUID routeId = UUID.randomUUID();
            AlertRouteBoardProjection existing = mock(AlertRouteBoardProjection.class);
            when(existing.getSystemKey()).thenReturn("kagi");
            when(existing.getBoardId()).thenReturn(UUID.randomUUID());
            when(alertRouteRepository.findBoardRouteById(organizationId, routeId)).thenReturn(Optional.of(existing));

            service.deleteAlertRoute(organizationId, routeId);

            verify(alertRouteRepository).deleteRouteById(organizationId, routeId);
            verify(alertRouteRepository, never()).findById(any());
        }
    }
}
