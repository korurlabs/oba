package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.device.dto.request.DeviceLoginSettingsUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.service.DeviceLoginSettingsQueryService;
import com.korur.oba.shrine.device.service.DeviceLoginSettingsService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * The Mac login settings endpoints, dispatched through a standalone MockMvc with the real exception handler and
 * bean validation, so the status codes are those the API serves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mac login settings endpoints")
class DeviceLoginSettingsControllerUnitTest {

    private static final String PATH = "/device-login-settings";
    private static final String ISSUER = "https://auth.example.com/realms/staff";
    // Not a real team: a placeholder of the right form.
    private static final String TEAM_ID = "TEAMID0000";

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceLoginSettingsService deviceLoginSettingsService;

    @Mock
    private DeviceLoginSettingsQueryService deviceLoginSettingsQueryService;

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
        mockMvc = MockMvcBuilders.standaloneSetup(new DeviceLoginSettingsController(deviceLoginSettingsService,
                        deviceLoginSettingsQueryService, loggingService))
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private static String aBody(String issuer, String teamId, long version) {
        return "{\"issuer\":\"" + issuer + "\",\"teamId\":\"" + teamId + "\",\"version\":" + version + "}";
    }

    @Nested
    @DisplayName("Showing where people sign in on the Macs")
    class GetSettings {

        @Test
        @DisplayName("An ADMIN may read the settings, and so may an OWNER")
        void handler_requiresAdmin() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DeviceLoginSettingsController.class.getMethod("getSettings", UUID.class);

            // Assert: the handler requires at least an ADMIN.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.ADMIN);
        }

        @Test
        @DisplayName("The settings of the organization in the header answer with the version a change sends back")
        void storedSettings_answerWithTheirVersion() throws Exception {
            // Arrange: the organization saved its settings twice.
            when(deviceLoginSettingsQueryService.getSettings(organizationId))
                    .thenReturn(new DeviceLoginSettingsResponse(ISSUER, TEAM_ID, 2L));

            // Act and Assert: the stored values and the version come back.
            mockMvc.perform(get(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.issuer").value(ISSUER))
                    .andExpect(jsonPath("$.data.teamId").value(TEAM_ID))
                    .andExpect(jsonPath("$.data.version").value(2));
        }

        @Test
        @DisplayName("An organization without settings answers 404 with DEV_NOT_007")
        void noSettings_answersNotFound() throws Exception {
            // Arrange: the organization has no settings.
            when(deviceLoginSettingsQueryService.getSettings(organizationId))
                    .thenThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_LOGIN_SETTINGS_FOUND));

            // Act and Assert
            mockMvc.perform(get(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_007"));
        }

        @Test
        @DisplayName("A malformed organization header answers 400 and reads nothing")
        void malformedOrganization_answersBadRequest() throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(get(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, "not-a-uuid"))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(deviceLoginSettingsQueryService);
        }
    }

    @Nested
    @DisplayName("Saving where people sign in on the Macs")
    class SaveSettings {

        @Test
        @DisplayName("Only an OWNER may save the settings, because the issuer signs people in on every Mac")
        void handler_requiresOwner() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DeviceLoginSettingsController.class.getMethod("saveSettings", User.class, UUID.class,
                    DeviceLoginSettingsUpdateRequest.class);

            // Assert: the handler requires an OWNER.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.OWNER);
        }

        @Test
        @DisplayName("Valid settings are passed on with the caller, the organization and the version read, and the "
                + "stored ones answer")
        void validSettings_answerTheStoredSettings() throws Exception {
            // Arrange: the service stores a change based on version 1.
            DeviceLoginSettingsUpdateRequest expectedRequest = new DeviceLoginSettingsUpdateRequest(ISSUER, TEAM_ID,
                    1L);
            when(deviceLoginSettingsService.saveSettings(user, organizationId, expectedRequest))
                    .thenReturn(new DeviceLoginSettingsResponse(ISSUER, TEAM_ID, 2L));

            // Act and Assert: the stored values come back with the new version.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(ISSUER, TEAM_ID, 1L)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.issuer").value(ISSUER))
                    .andExpect(jsonPath("$.data.version").value(2));
        }

        @ParameterizedTest
        @ValueSource(strings = {"STA_DEVICE_LOGIN_ISSUER_NOT_SERVED", "STA_DEVICE_LOGIN_SETTINGS_VERSION_OUTDATED"})
        @DisplayName("An issuer this server may not serve, or a change from an older copy, answers 409 with its code")
        void refusedChange_answersConflict(String errorName) throws Exception {
            // Arrange: the service refuses the change.
            ExceptionDomainDeviceError error = ExceptionDomainDeviceError.valueOf(errorName);
            when(deviceLoginSettingsService.saveSettings(eq(user), eq(organizationId),
                    any(DeviceLoginSettingsUpdateRequest.class)))
                    .thenThrow(new ConflictException(error));

            // Act and Assert: the code of the refusal comes back.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(ISSUER, TEAM_ID, 1L)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value(error.getCode()));
        }

        @ParameterizedTest
        @ValueSource(strings = {"http://auth.example.com/realms/staff", "https://auth.example.com/realms/staff/",
                "auth.example.com", ""})
        @DisplayName("An issuer that is not an HTTPS realm address without a trailing slash answers 422 and stores "
                + "nothing")
        void malformedIssuer_answersUnprocessable(String issuer) throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(issuer, TEAM_ID, 0L)))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(deviceLoginSettingsService);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "TEAMID000", "TEAMID00000", "teamid0000"})
        @DisplayName("A team ID that is not ten capital letters or digits answers 422 and stores nothing")
        void malformedTeamId_answersUnprocessable(String teamId) throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(ISSUER, teamId, 0L)))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(deviceLoginSettingsService);
        }

        @Test
        @DisplayName("A missing version answers 422, so no change skips the check against the stored settings")
        void missingVersion_answersUnprocessable() throws Exception {
            // Act and Assert: a body without the version it is based on is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"issuer\":\"" + ISSUER + "\",\"teamId\":\"" + TEAM_ID + "\"}"))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(deviceLoginSettingsService);
        }

        @Test
        @DisplayName("A body that is not JSON answers 400 and stores nothing")
        void bodyNotJson_answersBadRequest() throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"issuer\":"))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(deviceLoginSettingsService);
        }
    }

    @Nested
    @DisplayName("Removing where people sign in on the Macs")
    class RemoveSettings {

        @Test
        @DisplayName("Only an OWNER may remove the settings")
        void handler_requiresOwner() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DeviceLoginSettingsController.class.getMethod("removeSettings", User.class, UUID.class);

            // Assert: the handler requires an OWNER.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.OWNER);
        }

        @Test
        @DisplayName("A removal is passed on with the caller and the organization in the header")
        void storedSettings_areRemoved() throws Exception {
            // Act and Assert: the removal answers 200.
            mockMvc.perform(delete(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk());
            verify(deviceLoginSettingsService).removeSettings(user, organizationId);
        }

        @Test
        @DisplayName("An organization without settings answers 404 with DEV_NOT_007")
        void noSettings_answersNotFound() throws Exception {
            // Arrange: there is nothing to remove.
            doThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_LOGIN_SETTINGS_FOUND))
                    .when(deviceLoginSettingsService).removeSettings(user, organizationId);

            // Act and Assert
            mockMvc.perform(delete(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_007"));
        }
    }
}
