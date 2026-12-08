package com.korur.oba.apps.kazan.backup.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunListResponse;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStartedBy;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * The run list of the backup runs, dispatched through a standalone MockMvc so the filters bind as the API
 * serves them.
 */
@ExtendWith(MockitoExtension.class)
class BackupRunControllerUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private BackupRunQueryService runQueryService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        mockMvc = MockMvcBuilders.standaloneSetup(new BackupRunController(runQueryService, loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private BackupRunListResponse aRun(UUID sourceId) {
        return new BackupRunListResponse(UUID.randomUUID(), sourceId, "job-1", BackupRunStartedBy.MANUAL,
                BackupRunStatus.FAILED, Instant.parse("2026-12-08T04:00:00Z"), Instant.parse("2026-12-08T04:01:00Z"),
                60L, "UserErrorSomething", Instant.parse("2026-12-08T05:00:00Z"));
    }

    @Nested
    @DisplayName("listRuns")
    class ListRuns {

        @Test
        @DisplayName("A page of runs is answered with its starter, status, duration and error code")
        void runs_areAnsweredAsAPage() throws Exception {
            // Arrange: the query service returns one run on a page of one.
            UUID sourceId = UUID.randomUUID();
            Page<BackupRunListResponse> page = new PageImpl<>(List.of(aRun(sourceId)), PageRequest.of(0, 10), 1);
            when(runQueryService.listRuns(eq(organizationId), any(BackupRunQueryRequest.class))).thenReturn(page);

            // Act and assert: 200 with the run and the pagination details.
            mockMvc.perform(get("/kazan/backup-runs").header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].sourceId").value(sourceId.toString()))
                    .andExpect(jsonPath("$.data[0].startedBy").value("MANUAL"))
                    .andExpect(jsonPath("$.data[0].status").value("FAILED"))
                    .andExpect(jsonPath("$.data[0].durationSeconds").value(60))
                    .andExpect(jsonPath("$.data[0].errorCode").value("UserErrorSomething"))
                    .andExpect(jsonPath("$.pagination.totalElements").value(1));
        }

        @Test
        @DisplayName("The source, starter, status and start range filters bind to the query")
        void filters_bindToTheQuery() throws Exception {
            // Arrange: an empty page.
            UUID sourceId = UUID.randomUUID();
            when(runQueryService.listRuns(eq(organizationId), any(BackupRunQueryRequest.class)))
                    .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 10), 0));

            // Act: ask with every filter.
            mockMvc.perform(get("/kazan/backup-runs").header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .param("sourceId", sourceId.toString()).param("startedBy", "SCHEDULED")
                            .param("status", "COMPLETED").param("startedFrom", "2026-12-01T00:00:00Z")
                            .param("startedTo", "2026-12-05T00:00:00Z").param("sortBy", "finishedAt"))
                    .andExpect(status().isOk());

            // Assert: the query carries every filter.
            ArgumentCaptor<BackupRunQueryRequest> captor = ArgumentCaptor.forClass(BackupRunQueryRequest.class);
            verify(runQueryService).listRuns(eq(organizationId), captor.capture());
            BackupRunQueryRequest query = captor.getValue();
            assertThat(query.getSourceId()).isEqualTo(sourceId);
            assertThat(query.getStartedBy()).isEqualTo(BackupRunStartedBy.SCHEDULED);
            assertThat(query.getStatus()).isEqualTo(BackupRunStatus.COMPLETED);
            assertThat(query.getStartedFrom()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
            assertThat(query.getStartedTo()).isEqualTo(Instant.parse("2026-12-05T00:00:00Z"));
            assertThat(query.getSortBy()).isEqualTo("finishedAt");
        }

        @Test
        @DisplayName("A request without the organization header is refused with 400")
        void missingOrganizationHeader_isBadRequest() throws Exception {
            // Act and assert: 400 and no service call.
            mockMvc.perform(get("/kazan/backup-runs")).andExpect(status().isBadRequest());
            verifyNoInteractions(runQueryService);
        }

        @Test
        @DisplayName("Members and above may read runs, guests may not")
        void readIsOpenToMembers() throws Exception {
            // Arrange: the handler method of the controller.
            RequiredUserAccess access = BackupRunController.class.getMethod("listRuns", UUID.class,
                    BackupRunQueryRequest.class).getAnnotation(RequiredUserAccess.class);

            // Act and assert: the annotation asks for the member role.
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.MEMBER);
        }
    }
}
