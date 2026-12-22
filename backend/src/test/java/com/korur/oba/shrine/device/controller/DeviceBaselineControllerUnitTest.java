package com.korur.oba.shrine.device.controller;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.device.dto.request.DeviceBaselineUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceBaselineService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * The device baseline endpoints, dispatched through a standalone MockMvc with the real exception handler and bean
 * validation, so the status codes are those the API serves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device baseline endpoints")
class DeviceBaselineControllerUnitTest {

    private static final String PATH = "/device-baseline";
    private static final Instant CHANGED_AT = Instant.parse("2026-12-22T09:30:00Z");

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceBaselineQueryService deviceBaselineQueryService;

    @Mock
    private DeviceBaselineService deviceBaselineService;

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
        mockMvc = MockMvcBuilders.standaloneSetup(new DeviceBaselineController(deviceBaselineQueryService,
                        deviceBaselineService, loggingService))
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private static String aBody(int screenLockSeconds, int minimumPasswordLength, int updateDeadlineDays,
            String minimumMacosVersion) {
        return "{\"fileVaultRequired\":true,\"firewallEnabled\":true,\"screenLockSeconds\":" + screenLockSeconds
                + ",\"minimumPasswordLength\":" + minimumPasswordLength + ",\"updateDeadlineDays\":"
                + updateDeadlineDays + ",\"minimumMacosVersion\":\"" + minimumMacosVersion + "\",\"version\":0}";
    }

    @Nested
    @DisplayName("Getting the device baseline")
    class GetBaseline {

        @Test
        @DisplayName("An ADMIN may read the baseline, and so may an OWNER")
        void handler_requiresAdmin() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DeviceBaselineController.class.getMethod("getBaseline", UUID.class);

            // Assert: the handler requires at least an ADMIN.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.ADMIN);
        }

        @Test
        @DisplayName("The answer is the effective baseline of the organization in the header")
        void request_answersTheBaseline() throws Exception {
            // Arrange: the organization follows the defaults.
            when(deviceBaselineQueryService.getBaseline(organizationId))
                    .thenReturn(new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", null, null, null, null, 0L));

            // Act and Assert: the defaults come back without an editor.
            mockMvc.perform(get(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.screenLockSeconds").value(300))
                    .andExpect(jsonPath("$.data.minimumMacosVersion").value("14.0"))
                    .andExpect(jsonPath("$.data.updatedById").doesNotExist());
        }
    }

    @Nested
    @DisplayName("Replacing the device baseline")
    class UpdateBaseline {

        @Test
        @DisplayName("Only an OWNER may change the baseline, because a change reaches every Mac")
        void handler_requiresOwner() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DeviceBaselineController.class.getMethod("updateBaseline", User.class, UUID.class,
                    DeviceBaselineUpdateRequest.class);

            // Assert: the handler requires an OWNER.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.OWNER);
        }

        @Test
        @DisplayName("A valid baseline is passed on with the caller and the organization, and the new one answers")
        void validBaseline_answersTheNewBaseline() throws Exception {
            // Arrange: the service stores the change.
            when(deviceBaselineService.updateBaseline(eq(user), eq(organizationId),
                    any(DeviceBaselineUpdateRequest.class)))
                    .thenReturn(new DeviceBaselineResponse(true, true, 600, 16, 7, "15.1", CHANGED_AT, user.getId(),
                            "Ayse", "Yilmaz", 2L));

            // Act and Assert: the stored values come back.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(600, 16, 7, "15.1")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.screenLockSeconds").value(600))
                    .andExpect(jsonPath("$.data.updatedById").value(user.getId().toString()))
                    .andExpect(jsonPath("$.data.updatedByFirstName").value("Ayse"))
                    .andExpect(jsonPath("$.data.updatedAt").value("2026-12-22T09:30:00Z"))
                    .andExpect(jsonPath("$.data.version").value(2));
        }

        @ParameterizedTest
        @CsvSource({"59, 12, 14", "3601, 12, 14", "300, 7, 14", "300, 65, 14", "300, 12, 0", "300, 12, 31"})
        @DisplayName("A screen lock, password length or update deadline outside its bounds answers 422 and stores "
                + "nothing")
        void valueOutOfBounds_answersUnprocessable(int screenLockSeconds, int minimumPasswordLength,
                int updateDeadlineDays) throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(aBody(screenLockSeconds, minimumPasswordLength, updateDeadlineDays, "14.0")))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(deviceBaselineService);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "14", "14.x", "123.0", "14.0.0.1"})
        @DisplayName("A minimum macOS version that is not two or three short numbers answers 422 and stores nothing")
        void malformedVersion_answersUnprocessable(String minimumMacosVersion) throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(300, 12, 14, minimumMacosVersion)))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(deviceBaselineService);
        }

        @Test
        @DisplayName("A missing setting answers 422 instead of being read as off, and stores nothing")
        void missingSetting_answersUnprocessable() throws Exception {
            // Act and Assert: a body without fileVaultRequired is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"firewallEnabled\":true,\"screenLockSeconds\":300,"
                                    + "\"minimumPasswordLength\":12,\"updateDeadlineDays\":14,"
                                    + "\"minimumMacosVersion\":\"14.0\",\"version\":0}"))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(deviceBaselineService);
        }

        @Test
        @DisplayName("A missing version answers 422, so no change skips the check against the stored baseline")
        void missingVersion_answersUnprocessable() throws Exception {
            // Act and Assert: a body without the version it is based on is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"fileVaultRequired\":true,\"firewallEnabled\":true,\"screenLockSeconds\":300,"
                                    + "\"minimumPasswordLength\":12,\"updateDeadlineDays\":14,"
                                    + "\"minimumMacosVersion\":\"14.0\"}"))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(deviceBaselineService);
        }
    }
}
