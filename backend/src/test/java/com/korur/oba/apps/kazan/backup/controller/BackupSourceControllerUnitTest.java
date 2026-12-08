package com.korur.oba.apps.kazan.backup.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceContainerSummaryResponse;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceDetailResponse;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatusReason;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceSyncService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * The source detail read and the sync of a backup source, dispatched through a standalone MockMvc with
 * the real exception handler.
 */
@ExtendWith(MockitoExtension.class)
class BackupSourceControllerUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();

    @Mock
    private BackupSourceService sourceService;

    @Mock
    private BackupSourceSyncService sourceSyncService;

    @Mock
    private BackupSourceQueryService sourceQueryService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        BackupSourceController controller = new BackupSourceController(sourceService, sourceSyncService,
                sourceQueryService, loggingService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private BackupSourceDetailResponse aStorageBlobDetail() {
        return new BackupSourceDetailResponse(sourceId, "Documents", BackupSystem.AZURE_STORAGE_BLOB, "stdata",
                BackupSourceStatus.NEEDS_ATTENTION, BackupSourceStatusReason.CONTAINER_NOT_COVERED, null,
                Instant.parse("2026-12-08T04:00:00Z"), Instant.parse("2026-12-08T05:00:00Z"), 90, "P1D", 2,
                "prod-backups", UUID.randomUUID(), "Production", "/subscriptions/x/storageAccounts/stdata",
                UUID.randomUUID(), "Prod subscription", "rg-data", null, null, "rg-backup", "/inst/1", true, false,
                6, true, 7, 8, LocalTime.of(4, 0),
                List.of(new BackupSourceContainerSummaryResponse(UUID.randomUUID(), "docs", true),
                        new BackupSourceContainerSummaryResponse(UUID.randomUUID(), "media", false)),
                UUID.randomUUID(), Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-08T05:00:00Z"),
                null, null, true, null);
    }

    @Nested
    @DisplayName("getSource")
    class GetSource {

        @Test
        @DisplayName("A source of the organization is answered with its settings and containers")
        void sourceOfTheOrganization_isAnswered() throws Exception {
            // Arrange: the query service finds the source.
            when(sourceQueryService.getSourceDetail(organizationId, sourceId)).thenReturn(aStorageBlobDetail());

            // Act and assert: 200 with the detail, the time of day as HH:mm and both containers.
            mockMvc.perform(get("/kazan/backup-sources/" + sourceId)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.id").value(sourceId.toString()))
                    .andExpect(jsonPath("$.data.system").value("AZURE_STORAGE_BLOB"))
                    .andExpect(jsonPath("$.data.status").value("NEEDS_ATTENTION"))
                    .andExpect(jsonPath("$.data.statusReason").value("CONTAINER_NOT_COVERED"))
                    .andExpect(jsonPath("$.data.scheduleTime").value("04:00"))
                    .andExpect(jsonPath("$.data.containers.length()").value(2))
                    .andExpect(jsonPath("$.data.containers[1].inVaultCopy").value(false));
        }

        @Test
        @DisplayName("A source of another organization is answered 404 with KAZ_NOT_023")
        void otherOrganization_isNotFound() throws Exception {
            // Arrange: the query service finds no such source for the organization.
            when(sourceQueryService.getSourceDetail(organizationId, sourceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND));

            // Act and assert: 404 with the source-not-found code.
            mockMvc.perform(get("/kazan/backup-sources/" + sourceId)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_023"));
        }

        @Test
        @DisplayName("A malformed source id is answered 400 without a service call")
        void malformedSourceId_isBadRequest() throws Exception {
            // Act and assert: 400 and no service call.
            mockMvc.perform(get("/kazan/backup-sources/not-a-uuid")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(sourceQueryService);
        }

        @Test
        @DisplayName("Members and above may read a source, guests may not")
        void readIsOpenToMembers() throws Exception {
            // Arrange: the handler method of the controller.
            RequiredUserAccess access = BackupSourceController.class
                    .getMethod("getSource", UUID.class, UUID.class).getAnnotation(RequiredUserAccess.class);

            // Act and assert: the annotation asks for the member role.
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.MEMBER);
        }
    }

    @Nested
    @DisplayName("syncSource")
    class SyncSource {

        @Test
        @DisplayName("A sync answers the detail of the source, read again")
        void sync_answersTheDetail() throws Exception {
            // Arrange: the sync service returns the refreshed detail.
            when(sourceSyncService.syncSourceNow(organizationId, sourceId)).thenReturn(aStorageBlobDetail());

            // Act and assert: 200 with the detail.
            mockMvc.perform(post("/kazan/backup-sources/" + sourceId + "/sync")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.name").value("Documents"))
                    .andExpect(jsonPath("$.data.vaultName").value("prod-backups"));
        }

        @Test
        @DisplayName("Only organization admins may sync a source")
        void syncIsRestrictedToAdmins() throws Exception {
            // Arrange: the handler method of the controller.
            RequiredUserAccess access = BackupSourceController.class
                    .getMethod("syncSource", UUID.class, UUID.class).getAnnotation(RequiredUserAccess.class);

            // Act and assert: the annotation asks for the admin role.
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.ADMIN);
        }
    }

    @Nested
    @DisplayName("deleteSource")
    class DeleteSource {

        @Test
        @DisplayName("A deleted source answers 200 without data")
        void delete_answersOk() throws Exception {
            // Act and assert: 200 and the service was asked to delete the source.
            mockMvc.perform(delete("/kazan/backup-sources/" + sourceId)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true));
            verify(sourceService).deleteSource(organizationId, sourceId);
        }
    }
}
