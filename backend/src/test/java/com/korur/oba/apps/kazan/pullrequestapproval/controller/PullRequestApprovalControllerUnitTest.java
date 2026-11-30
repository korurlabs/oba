package com.korur.oba.apps.kazan.pullrequestapproval.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.controller.PullRequestApprovalControllerResponseConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.request.PullRequestApprovalQueryRequest;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.request.PullRequestApprovalRequest;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalResponse;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalViewResponse;
import com.korur.oba.apps.kazan.pullrequestapproval.mapper.PullRequestApprovalMapper;
import com.korur.oba.apps.kazan.pullrequestapproval.mapper.PullRequestApprovalMapperImpl;
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalQueryService;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalService;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class PullRequestApprovalControllerUnitTest {

    @Mock
    private PullRequestApprovalService pullRequestApprovalService;
    @Mock
    private PullRequestApprovalQueryService pullRequestApprovalQueryService;

    private final PullRequestApprovalMapper mapper = new PullRequestApprovalMapperImpl();
    private final UUID organizationId = UUID.randomUUID();
    private final User user = PullRequestApprovalMocks.user("Ada", "Lovelace");

    private PullRequestApprovalController controller;

    @BeforeEach
    void setUp() {
        controller = new PullRequestApprovalController(pullRequestApprovalService, pullRequestApprovalQueryService,
                new LoggingService());
    }

    @Test
    void getApprovalView_readsThroughTheQueryServiceAndReturns200() {
        // Arrange
        PullRequestApprovalQueryRequest query = new PullRequestApprovalQueryRequest();
        query.setRepository(PullRequestApprovalMocks.REPOSITORY_FULL_NAME);
        query.setNumber(PullRequestApprovalMocks.NUMBER);
        PullRequestApprovalViewResponse view = mapper.toViewResponse(PullRequestApprovalMocks.review(), true, null);
        when(pullRequestApprovalQueryService.getApprovalView(user, organizationId, query)).thenReturn(view);

        // Act
        ResponseEntity<CustomResponse<PullRequestApprovalViewResponse>> response =
                controller.getApprovalView(user, organizationId, query);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().message()).isEqualTo(
                PullRequestApprovalControllerResponseConstant.RESPONSE_PULL_REQUEST_APPROVAL_VIEW_RETRIEVED);
        assertThat(response.getBody().data()).isEqualTo(view);
    }

    @Test
    void approve_returns201WithTheStoredApproval() {
        // Arrange
        PullRequestApprovalRequest request = new PullRequestApprovalRequest(
                PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER,
                PullRequestApprovalMocks.HEAD_SHA);
        PullRequestApprovalResponse approval = mapper.toResponse(
                PullRequestApprovalMocks.approval(organizationId, user));
        when(pullRequestApprovalService.approve(user, organizationId, request)).thenReturn(approval);

        // Act
        ResponseEntity<CustomResponse<PullRequestApprovalResponse>> response =
                controller.approve(user, organizationId, request);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().message())
                .isEqualTo(PullRequestApprovalControllerResponseConstant.RESPONSE_PULL_REQUEST_APPROVED);
        assertThat(response.getBody().data()).isEqualTo(approval);
        assertThat(response.getBody().data().warnings()).isEqualTo(List.of());
    }

    @Test
    void approve_refusedApprover_propagatesForbidden() {
        // Arrange
        PullRequestApprovalRequest request = new PullRequestApprovalRequest(
                PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER,
                PullRequestApprovalMocks.HEAD_SHA);
        when(pullRequestApprovalService.approve(user, organizationId, request)).thenThrow(
                new ForbiddenException(ExceptionDomainKazanError.SEC_PULL_REQUEST_APPROVAL_REFUSED, Map.of()));

        // Act and assert
        assertThatThrownBy(() -> controller.approve(user, organizationId, request))
                .isInstanceOf(ForbiddenException.class);
    }
}
