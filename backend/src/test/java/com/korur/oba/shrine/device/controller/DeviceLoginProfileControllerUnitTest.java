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
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.service.DeviceLoginProfileService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * The endpoint that renews the login profile of one Mac, dispatched through a standalone MockMvc with the real
 * exception handler, so the status codes are those the API serves.
 *
 * Bigger picture:
 * The access rule is read from the handler here; the interceptor that enforces it runs in the integration test.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mac login profile endpoint")
class DeviceLoginProfileControllerUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();

    @Mock
    private DeviceLoginProfileService deviceLoginProfileService;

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
        mockMvc = MockMvcBuilders.standaloneSetup(new DeviceLoginProfileController(deviceLoginProfileService,
                        loggingService))
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private String pathOf(UUID device) {
        return "/devices/" + device + "/login-profile/renew";
    }

    @Nested
    @DisplayName("Renewing the login profile of a Mac")
    class RenewLoginProfile {

        @Test
        @DisplayName("An ADMIN may renew a profile, and so may an OWNER")
        void handler_requiresAdmin() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DeviceLoginProfileController.class.getMethod("renewLoginProfile", User.class,
                    UUID.class, UUID.class);

            // Assert: the handler requires at least an ADMIN.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.ADMIN);
        }

        @Test
        @DisplayName("The caller, the organization in the header and the Mac in the path reach the service")
        void request_reachesTheService() throws Exception {
            // Act and Assert: the request is answered with 200.
            mockMvc.perform(post(pathOf(deviceId)).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk());

            // Assert: the service renews the profile of that Mac for that caller.
            verify(deviceLoginProfileService).renewLoginProfile(user, organizationId, deviceId);
        }

        @Test
        @DisplayName("A device the organization does not have answers 404 DEV_NOT_001")
        void unknownDevice_answersNotFound() throws Exception {
            // Arrange: the organization has no such device.
            doThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_FOUND))
                    .when(deviceLoginProfileService).renewLoginProfile(user, organizationId, deviceId);

            // Act and Assert: the code of the refusal comes back.
            mockMvc.perform(post(pathOf(deviceId)).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
        }

        @Test
        @DisplayName("A Mac without an active enrollment answers 409 DEV_STA_001")
        void unenrolledMac_answersConflict() throws Exception {
            // Arrange: the Mac left management.
            doThrow(new ConflictException(ExceptionDomainDeviceError.STA_DEVICE_NOT_ENROLLED))
                    .when(deviceLoginProfileService).renewLoginProfile(user, organizationId, deviceId);

            // Act and Assert: the code of the refusal comes back.
            mockMvc.perform(post(pathOf(deviceId)).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_001"));
        }

        @Test
        @DisplayName("A device ID that is not a UUID answers 400 and reaches no service")
        void malformedDeviceId_answersBadRequest() throws Exception {
            // Act and Assert: the path is refused before the service.
            mockMvc.perform(post("/devices/not-a-uuid/login-profile/renew")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(deviceLoginProfileService);
        }

        @Test
        @DisplayName("A request without the organization header answers 400 and reaches no service")
        void missingOrganization_answersBadRequest() throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(post(pathOf(deviceId)))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(deviceLoginProfileService);
        }
    }
}
