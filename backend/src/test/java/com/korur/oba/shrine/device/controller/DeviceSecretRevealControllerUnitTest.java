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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.device.dto.request.DeviceSecretRevealRequest;
import com.korur.oba.shrine.device.dto.response.DeviceFileVaultKeyRevealResponse;
import com.korur.oba.shrine.device.service.DeviceSecretRevealService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * The FileVault key reveal endpoint, dispatched through a standalone MockMvc with the real exception
 * handler, so the status codes and the caching header are those the API serves.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Secret reveal endpoints")
class DeviceSecretRevealControllerUnitTest {

    private static final String RECOVERY_KEY = "AAAA-BBBB-CCCC-DDDD-EEEE-FFFF";
    private static final String REASON_BODY = "{\"reason\":\"Ayse is locked out of her Mac\"}";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();

    @Mock
    private DeviceSecretRevealService deviceSecretRevealService;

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
        mockMvc = MockMvcBuilders.standaloneSetup(new DeviceSecretRevealController(deviceSecretRevealService,
                        loggingService))
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private String path() {
        return "/devices/" + deviceId + "/filevault-key/reveal";
    }

    @Nested
    @DisplayName("revealFileVaultKey")
    class RevealFileVaultKey {

        @Test
        @DisplayName("Only an OWNER may reveal a key")
        void handler_requiresOwner() throws NoSuchMethodException {
            // Act
            Method handler = DeviceSecretRevealController.class.getMethod("revealFileVaultKey", User.class,
                    UUID.class, UUID.class, DeviceSecretRevealRequest.class);

            // Assert
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value()).isEqualTo(OrganizationMemberRole.OWNER);
        }

        @Test
        @DisplayName("The key is answered once with Cache-Control no-store, Pragma no-cache and Expires 0")
        void reveal_answersTheKeyNotStored() throws Exception {
            // Arrange
            when(deviceSecretRevealService.revealFileVaultKey(user, organizationId, deviceId,
                    "Ayse is locked out of her Mac")).thenReturn(DeviceFileVaultKeyRevealResponse.builder()
                    .deviceId(deviceId).serialNumber("C02XK1ABJGH5").recoveryKey(RECOVERY_KEY)
                    .escrowedAt(Instant.parse("2026-12-01T08:00:00Z")).build());

            // Act and Assert
            mockMvc.perform(post(path()).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(REASON_BODY))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(header().string(HttpHeaders.PRAGMA, "no-cache"))
                    .andExpect(header().string(HttpHeaders.EXPIRES, "0"))
                    .andExpect(jsonPath("$.data.recoveryKey").value(RECOVERY_KEY))
                    .andExpect(jsonPath("$.data.serialNumber").value("C02XK1ABJGH5"));
        }

        @Test
        @DisplayName("A blank reason answers 422 and reveals nothing")
        void blankReason_answersUnprocessable() throws Exception {
            // Act and Assert
            mockMvc.perform(post(path()).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"  \"}"))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(deviceSecretRevealService);
        }

        @Test
        @DisplayName("A spent reveal budget answers 429 without a key")
        void budgetSpent_answersTooManyRequests() throws Exception {
            // Arrange
            when(deviceSecretRevealService.revealFileVaultKey(any(), any(), any(), any()))
                    .thenThrow(new TooManyRequestsException());

            // Act and Assert
            mockMvc.perform(post(path()).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(REASON_BODY))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
    }
}
