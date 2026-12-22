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
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.device.dto.request.CompanyPortalPackageUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.service.DevicePackageService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * The Company Portal registration endpoint, dispatched through a standalone MockMvc with the real exception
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

    private static final String PATH = "/device-packages/company-portal";
    private static final String SHA256 = "c".repeat(64);
    private static final String PACKAGE_URL = "https://downloads.example.com/CompanyPortal-Installer.pkg";

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DevicePackageService devicePackageService;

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
        mockMvc = MockMvcBuilders.standaloneSetup(new DevicePackageController(devicePackageService, loggingService))
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private static String aBody(String packageUrl, String packageSha256, long packageSizeBytes) {
        return "{\"bundleVersion\":\"5.2409.1\",\"packageUrl\":\"" + packageUrl + "\",\"packageSha256\":\""
                + packageSha256 + "\",\"packageSizeBytes\":" + packageSizeBytes + "}";
    }

    @Nested
    @DisplayName("Registering Company Portal")
    class SaveCompanyPortal {

        @Test
        @DisplayName("Only an OWNER may register the package, because it reaches every Mac")
        void handler_requiresOwner() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DevicePackageController.class.getMethod("saveCompanyPortal", User.class, UUID.class,
                    CompanyPortalPackageUpdateRequest.class);

            // Assert: the handler requires an OWNER.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.OWNER);
        }

        @Test
        @DisplayName("A valid registration answers the stored package")
        void validRegistration_answersThePackage() throws Exception {
            // Arrange: the service stores the package.
            UUID packageId = UUID.randomUUID();
            when(devicePackageService.saveCompanyPortal(eq(user), eq(organizationId),
                    any(CompanyPortalPackageUpdateRequest.class))).thenReturn(DevicePackageResponse.builder()
                    .id(packageId)
                    .identifier("com.microsoft.CompanyPortalMac")
                    .displayName("Company Portal")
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
                    .andExpect(jsonPath("$.data.identifier").value("com.microsoft.CompanyPortalMac"))
                    .andExpect(jsonPath("$.data.packageSha256").value(SHA256));
        }

        @ParameterizedTest
        @ValueSource(strings = {"http://downloads.example.com/CompanyPortal-Installer.pkg", "ftp://example.com/a.pkg",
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
                            .content("{\"packageUrl\":\"" + PACKAGE_URL + "\",\"packageSha256\":\"" + SHA256
                                    + "\",\"packageSizeBytes\":1000}"))
                    .andExpect(status().isUnprocessableEntity());
            verifyNoInteractions(devicePackageService);
        }
    }
}
