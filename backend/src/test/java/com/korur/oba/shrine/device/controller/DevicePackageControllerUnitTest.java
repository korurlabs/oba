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
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.device.dto.request.DevicePackageUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.service.DevicePackageQueryService;
import com.korur.oba.shrine.device.service.DevicePackageService;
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
 * The endpoints of the required apps, dispatched through a standalone MockMvc with the real exception
 * handler and bean validation, so the status codes are those the API serves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device package endpoints")
class DevicePackageControllerUnitTest {

    private static final String PATH = "/device-packages";
    private static final String SHA256 = "c".repeat(64);
    private static final String PACKAGE_URL = "https://downloads.example.com/KorurLogin.pkg";

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DevicePackageService devicePackageService;

    @Mock
    private DevicePackageQueryService devicePackageQueryService;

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
        mockMvc = MockMvcBuilders.standaloneSetup(new DevicePackageController(devicePackageService,
                        devicePackageQueryService, loggingService))
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private static String aBody(String packageUrl, String packageSha256, long packageSizeBytes) {
        return "{\"identifier\":\"com.korur.login\",\"displayName\":\"Korur Login\","
                + "\"bundleVersion\":\"5.2409.1\",\"packageUrl\":\"" + packageUrl + "\",\"packageSha256\":\""
                + packageSha256 + "\",\"packageSizeBytes\":" + packageSizeBytes + "}";
    }

    @Nested
    @DisplayName("Registering a required app")
    class RegisterRequiredApp {

        @Test
        @DisplayName("Only an OWNER may register the package, because it reaches every Mac")
        void handler_requiresOwner() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DevicePackageController.class.getMethod("registerRequiredApp", User.class, UUID.class,
                    DevicePackageUpdateRequest.class);

            // Assert: the handler requires an OWNER.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.OWNER);
        }

        @Test
        @DisplayName("A valid registration answers the stored package")
        void validRegistration_answersThePackage() throws Exception {
            // Arrange: the service stores the package.
            UUID packageId = UUID.randomUUID();
            when(devicePackageService.registerRequiredApp(eq(user), eq(organizationId),
                    any(DevicePackageUpdateRequest.class))).thenReturn(DevicePackageResponse.builder()
                    .id(packageId)
                    .identifier("com.korur.login")
                    .displayName("Korur Login")
                    .bundleVersion("5.2409.1")
                    .packageUrl(PACKAGE_URL)
                    .packageSha256(SHA256)
                    .packageSizeBytes(1000L)
                    .build());

            // Act and Assert: the response carries the stored package.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(PACKAGE_URL, SHA256, 1000L)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(packageId.toString()))
                    .andExpect(jsonPath("$.data.identifier").value("com.korur.login"))
                    .andExpect(jsonPath("$.data.packageSha256").value(SHA256));
        }

        @ParameterizedTest
        @ValueSource(strings = {"http://downloads.example.com/KorurLogin.pkg", "ftp://example.com/a.pkg",
                "https://", "https://downloads.example.com/a b.pkg"})
        @DisplayName("An address that is not HTTPS answers 422 and stores nothing")
        void addressNotHttps_answersUnprocessable(String packageUrl) throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(packageUrl, SHA256, 1000L)))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(devicePackageService);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC", "c", "zz"})
        @DisplayName("A hash that is not 64 lowercase hex characters answers 422 and stores nothing")
        void malformedHash_answersUnprocessable(String packageSha256) throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(PACKAGE_URL, packageSha256, 1000L)))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(devicePackageService);
        }

        @ParameterizedTest
        @ValueSource(longs = {0L, -1L})
        @DisplayName("A size that is not positive answers 422 and stores nothing")
        void sizeNotPositive_answersUnprocessable(long packageSizeBytes) throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(aBody(PACKAGE_URL, SHA256, packageSizeBytes)))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(devicePackageService);
        }

        @Test
        @DisplayName("A missing version answers 422 and stores nothing")
        void missingVersion_answersUnprocessable() throws Exception {
            // Act and Assert: a body without bundleVersion is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"identifier\":\"com.korur.login\",\"displayName\":\"Korur Login\","
                                    + "\"packageUrl\":\"" + PACKAGE_URL + "\",\"packageSha256\":\"" + SHA256
                                    + "\",\"packageSizeBytes\":1000}"))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(devicePackageService);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "korur", "com.korur.login ", "com..login", "com.korur/login"})
        @DisplayName("A bundle identifier that is not a reverse-DNS name answers 422 and stores nothing")
        void malformedIdentifier_answersUnprocessable(String identifier) throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(aBody(PACKAGE_URL, SHA256, 1000L).replace("com.korur.login", identifier)))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(devicePackageService);
        }

        @Test
        @DisplayName("A blank name answers 422 and stores nothing")
        void blankName_answersUnprocessable() throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(aBody(PACKAGE_URL, SHA256, 1000L).replace("Korur Login", " ")))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(devicePackageService);
        }

        @Test
        @DisplayName("A missing size answers 422 instead of being read as zero, and stores nothing")
        void missingSize_answersUnprocessable() throws Exception {
            // Arrange: a body without packageSizeBytes, which is a primitive.
            String body = aBody(PACKAGE_URL, SHA256, 1000L).replace(",\"packageSizeBytes\":1000", "");

            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(devicePackageService);
        }

        @Test
        @DisplayName("A body that is not JSON answers 400 and stores nothing")
        void bodyNotJson_answersBadRequest() throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(put(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":"))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(devicePackageService);
        }
    }

    @Nested
    @DisplayName("Listing the required apps")
    class ListRequiredApps {

        @Test
        @DisplayName("An ADMIN may read the list, as with the devices themselves")
        void handler_requiresAdmin() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DevicePackageController.class.getMethod("listRequiredApps", UUID.class);

            // Assert: the handler requires an ADMIN.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.ADMIN);
        }

        @Test
        @DisplayName("The required apps of the organization are answered")
        void requiredApps_areAnswered() throws Exception {
            // Arrange: the organization requires one app.
            when(devicePackageQueryService.listRequiredApps(organizationId)).thenReturn(List.of(
                    DevicePackageResponse.builder().id(UUID.randomUUID()).identifier("com.korur.login").build()));

            // Act and Assert: the list carries the app.
            mockMvc.perform(get(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].identifier").value("com.korur.login"));
        }
    }

    @Nested
    @DisplayName("Stopping to require an app")
    class StopRequiringApp {

        private final UUID packageId = UUID.randomUUID();

        @Test
        @DisplayName("Only an OWNER may stop requiring an app")
        void handler_requiresOwner() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DevicePackageController.class.getMethod("stopRequiringApp", User.class, UUID.class,
                    UUID.class);

            // Assert: the handler requires an OWNER.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.OWNER);
        }

        @Test
        @DisplayName("A required app is dropped")
        void requiredApp_isDropped() throws Exception {
            // Act and Assert: the request succeeds and reaches the service with the caller and the ids.
            mockMvc.perform(delete(PATH + "/" + packageId)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk());
            verify(devicePackageService).stopRequiringApp(user, organizationId, packageId);
        }

        @Test
        @DisplayName("An app the organization does not require answers 404 DEV_NOT_006")
        void unknownApp_answersNotFound() throws Exception {
            // Arrange: the organization requires no such app.
            doThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_PACKAGE_FOUND))
                    .when(devicePackageService).stopRequiringApp(user, organizationId, packageId);

            // Act and Assert: the answer names the package code.
            mockMvc.perform(delete(PATH + "/" + packageId)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_006"));
        }

        @Test
        @DisplayName("A package ID that is not a UUID answers 400 and changes nothing")
        void malformedPackageId_answersBadRequest() throws Exception {
            // Act and Assert: the request is refused before the service.
            mockMvc.perform(delete(PATH + "/not-a-uuid")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(devicePackageService);
        }
    }
}
