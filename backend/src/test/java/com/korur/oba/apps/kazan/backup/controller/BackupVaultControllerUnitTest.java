package com.korur.oba.apps.kazan.backup.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowResult;
import com.korur.oba.apps.kazan.backup.dto.request.BackupVaultCreateRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceSummaryResponse;
import com.korur.oba.apps.kazan.backup.dto.response.BackupVaultDetailResponse;
import com.korur.oba.apps.kazan.backup.service.BackupVaultDiscoveryService;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * The follow request of an Azure Backup vault, dispatched through a standalone MockMvc with the real
 * exception handler, so the status codes and the error bodies are those the API serves.
 */
@ExtendWith(MockitoExtension.class)
class BackupVaultControllerUnitTest {

    private static final String PATH = "/kazan/backup-vaults";
    private static final String VAULT_ID = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/prod/"
            + "providers/Microsoft.DataProtection/backupVaults/prod-backups";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private BackupVaultDiscoveryService vaultDiscoveryService;

    private User user;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        user = User.builder().build();
        user.setId(UUID.randomUUID());
        LoggingService loggingService = new LoggingService();
        HandlerMethodArgumentResolver userResolver = new HandlerMethodArgumentResolver() {
            @Override
            public boolean supportsParameter(MethodParameter parameter) {
                return parameter.hasParameterAnnotation(GetUser.class);
            }

            @Override
            public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                          NativeWebRequest request, WebDataBinderFactory binderFactory) {
                return user;
            }
        };
        mockMvc = MockMvcBuilders.standaloneSetup(new BackupVaultController(vaultDiscoveryService, loggingService))
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private String body(String resourceId) {
        return "{\"connectionId\":\"" + connectionId + "\",\"resourceId\":\"" + resourceId + "\"}";
    }

    private BackupVaultDetailResponse aVault(List<BackupSourceSummaryResponse> sources) {
        return new BackupVaultDetailResponse(UUID.randomUUID(), "prod-backups", VAULT_ID, sources, List.of());
    }

    @Test
    @DisplayName("Only organization admins may follow a vault")
    void followVault_isRestrictedToAdmins() throws Exception {
        // Arrange: the handler method of the controller.
        RequiredUserAccess access = BackupVaultController.class
                .getMethod("followVault", User.class, UUID.class, BackupVaultCreateRequest.class)
                .getAnnotation(RequiredUserAccess.class);

        // Act and assert: the annotation asks for the admin role.
        assertThat(access.value()).isEqualTo(OrganizationMemberRole.ADMIN);
    }

    @Nested
    @DisplayName("followVault")
    class FollowVault {

        @Test
        @DisplayName("A vault followed for the first time answers 201 with the sources added")
        void followedNow_answersCreated() throws Exception {
            // Arrange: the service reports that this request started following the vault.
            BackupSourceSummaryResponse source = new BackupSourceSummaryResponse(UUID.randomUUID(), "stdata (prod)");
            when(vaultDiscoveryService.followVault(eq(user), eq(organizationId), any(BackupVaultCreateRequest.class)))
                    .thenReturn(new BackupVaultFollowResult(aVault(List.of(source)), true));

            // Act and assert: 201 with the vault and its source.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body(VAULT_ID)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.name").value("prod-backups"))
                    .andExpect(jsonPath("$.data.resourceId").value(VAULT_ID))
                    .andExpect(jsonPath("$.data.sources[0].name").value("stdata (prod)"));
        }

        @Test
        @DisplayName("A vault already followed answers 200 with the sources added now, possibly none")
        void alreadyFollowed_answersOk() throws Exception {
            // Arrange: the service reports that the vault was followed before.
            when(vaultDiscoveryService.followVault(eq(user), eq(organizationId), any(BackupVaultCreateRequest.class)))
                    .thenReturn(new BackupVaultFollowResult(aVault(List.of()), false));

            // Act and assert: 200 with an empty source list.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body(VAULT_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.sources").isEmpty());
        }

        @Test
        @DisplayName("The request values reach the service unchanged")
        void request_reachesTheService() throws Exception {
            // Arrange: any answer.
            when(vaultDiscoveryService.followVault(eq(user), eq(organizationId), any(BackupVaultCreateRequest.class)))
                    .thenReturn(new BackupVaultFollowResult(aVault(List.of()), true));

            // Act: send the request.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                    .contentType(MediaType.APPLICATION_JSON).content(body(VAULT_ID)));

            // Assert: the service got the connection and the resource id.
            verify(vaultDiscoveryService).followVault(user, organizationId,
                    new BackupVaultCreateRequest(connectionId, VAULT_ID));
        }

        @Test
        @DisplayName("A blank resource id is refused with 422 before the service is called")
        void blankResourceId_isUnprocessable() throws Exception {
            // Arrange: a body with a blank resource id.
            String blank = body("  ");

            // Act and assert: 422 and no service call.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(blank))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(vaultDiscoveryService);
        }

        @Test
        @DisplayName("A body without a connection id is refused with 422")
        void missingConnectionId_isUnprocessable() throws Exception {
            // Arrange: a body with no connection.
            String noConnection = "{\"resourceId\":\"" + VAULT_ID + "\"}";

            // Act and assert: 422 and no service call.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(noConnection))
                    .andExpect(status().isUnprocessableEntity());
            verify(vaultDiscoveryService, never()).followVault(any(), any(), any());
        }

        @Test
        @DisplayName("A resource id that is not a backup vault is refused with 422 and its error code")
        void notABackupVault_isUnprocessable() throws Exception {
            // Arrange: the service refuses the resource type.
            when(vaultDiscoveryService.followVault(eq(user), eq(organizationId), any(BackupVaultCreateRequest.class)))
                    .thenThrow(new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_NOT_BACKUP_VAULT));

            // Act and assert: 422 with AZR_VAL_004.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body(VAULT_ID)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("AZR_VAL_004"));
        }

        @Test
        @DisplayName("A vault Azure does not show is refused with 404 and its error code")
        void vaultNotVisible_isNotFound() throws Exception {
            // Arrange: the service finds no such vault in Azure.
            when(vaultDiscoveryService.followVault(eq(user), eq(organizationId), any(BackupVaultCreateRequest.class)))
                    .thenThrow(new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_BACKUP_VAULT_FOUND));

            // Act and assert: 404 with AZR_NOT_004.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body(VAULT_ID)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("AZR_NOT_004"));
        }

        @Test
        @DisplayName("A request without the organization header is refused with 400")
        void missingOrganizationHeader_isBadRequest() throws Exception {
            // Act and assert: 400 and no service call.
            mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body(VAULT_ID)))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(vaultDiscoveryService);
        }
    }
}
