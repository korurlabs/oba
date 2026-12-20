package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.connect.apple.service.AppleConnectionService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * The Apple connection endpoints, dispatched through a standalone MockMvc with the real exception
 * handler, so the status codes, error codes and the download's headers are those the API serves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Apple connection endpoints")
class AppleConnectionControllerUnitTest {

    private static final String PATH = "/apple/connections";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionService appleConnectionService;

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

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
        mockMvc = MockMvcBuilders.standaloneSetup(new AppleConnectionController(appleConnectionService,
                        appleConnectionQueryService, loggingService))
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private AppleConnectionResponse aResponse() {
        return AppleConnectionResponse.builder()
                .id(connectionId)
                .status(AppleConnectionStatus.PENDING)
                .deviceCaNotAfter(Instant.parse("2046-12-20T09:30:00Z"))
                .profileSigningNotAfter(Instant.parse("2031-12-20T09:30:00Z"))
                .filevaultEscrowNotAfter(Instant.parse("2046-12-20T09:30:00Z"))
                .abmCertificateNotAfter(Instant.parse("2031-12-20T09:30:00Z"))
                .apnsRenewalPending(false)
                .createdAt(Instant.parse("2026-12-20T09:30:00Z"))
                .updatedAt(Instant.parse("2026-12-20T09:30:00Z"))
                .build();
    }

    @Test
    @DisplayName("Every handler is restricted to organization admins")
    void everyHandler_isRestrictedToAdmins() {
        // Arrange: the handler methods of the controller.
        Method[] methods = AppleConnectionController.class.getDeclaredMethods();
        int handlers = 0;

        // Act and Assert: each public handler asks for the admin role.
        for (Method method : methods) {
            if (!Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            RequiredUserAccess access = method.getAnnotation(RequiredUserAccess.class);
            assertThat(access).as(method.getName()).isNotNull();
            assertThat(access.value()).as(method.getName()).isEqualTo(OrganizationMemberRole.ADMIN);
            handlers++;
        }
        assertThat(handlers).isEqualTo(8);
    }

    @Nested
    @DisplayName("listConnections")
    class ListConnections {

        @Test
        @DisplayName("The organization's connection is listed")
        void connection_isListed() throws Exception {
            // Arrange: the organization has its connection.
            when(appleConnectionQueryService.listConnections(organizationId)).thenReturn(List.of(aResponse()));

            // Act and Assert: 200 with the one connection.
            mockMvc.perform(get(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(connectionId.toString()))
                    .andExpect(jsonPath("$.data[0].status").value("PENDING"));
        }
    }

    @Nested
    @DisplayName("getConnection")
    class GetConnection {

        @Test
        @DisplayName("The connection is answered without any key material")
        void connection_isAnsweredWithoutKeys() throws Exception {
            // Arrange: the organization has the connection.
            when(appleConnectionQueryService.getConnection(organizationId, connectionId)).thenReturn(aResponse());

            // Act and Assert: 200 with the connection's dates and no key field.
            mockMvc.perform(get(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID,
                            organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(connectionId.toString()))
                    .andExpect(jsonPath("$.data.deviceCaNotAfter").exists())
                    .andExpect(jsonPath("$.data.apnsRenewalPending").value(false))
                    .andExpect(jsonPath("$.data.abmKeyEncrypted").doesNotExist())
                    .andExpect(jsonPath("$.data.abmCertificate").doesNotExist());
        }

        @Test
        @DisplayName("A connection of another organization answers 404 APL_NOT_001")
        void connectionOfAnotherOrganization_answersNotFound() throws Exception {
            // Arrange: the service finds no such connection in the organization.
            when(appleConnectionQueryService.getConnection(organizationId, connectionId))
                    .thenThrow(new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND));

            // Act and Assert: 404 with the code.
            mockMvc.perform(get(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID,
                            organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("APL_NOT_001"));
        }
    }

    @Nested
    @DisplayName("createConnection")
    class CreateConnection {

        @Test
        @DisplayName("A create without a body answers 201 with the new connection")
        void create_answersCreated() throws Exception {
            // Arrange: the service creates the connection for the admin.
            when(appleConnectionService.createConnection(user, organizationId)).thenReturn(aResponse());

            // Act and Assert: 201 with the connection.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.id").value(connectionId.toString()));
        }

        @Test
        @DisplayName("A second create answers 409 APL_STA_001")
        void secondCreate_answersConflict() throws Exception {
            // Arrange: the organization already has its connection.
            when(appleConnectionService.createConnection(user, organizationId))
                    .thenThrow(new ConflictException(ExceptionDomainAppleError.STA_APPLE_CONNECTION_EXISTS));

            // Act and Assert: 409 with the code.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("APL_STA_001"));
        }
    }

    @Nested
    @DisplayName("deleteConnection")
    class DeleteConnection {

        @Test
        @DisplayName("A delete answers 200 and is done by the service for the admin")
        void delete_answersOk() throws Exception {
            // Act and Assert: 200.
            mockMvc.perform(delete(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID,
                            organizationId))
                    .andExpect(status().isOk());

            // Assert: the service deleted the connection for the admin.
            verify(appleConnectionService).deleteConnection(user, organizationId, connectionId);
        }

        @Test
        @DisplayName("A delete while a Mac is enrolled answers 409 APL_STA_002")
        void enrolledMac_answersConflict() throws Exception {
            // Arrange: a Mac of the organization is enrolled.
            doThrow(new ConflictException(ExceptionDomainAppleError.STA_APPLE_CONNECTION_IN_USE))
                    .when(appleConnectionService).deleteConnection(user, organizationId, connectionId);

            // Act and Assert: 409 with the code.
            mockMvc.perform(delete(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID,
                            organizationId))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("APL_STA_002"));
        }
    }

    @Nested
    @DisplayName("getAbmCertificate")
    class GetAbmCertificate {

        @Test
        @DisplayName("The certificate is answered as a PEM file attachment")
        void certificate_isAnsweredAsPemAttachment() throws Exception {
            // Arrange: the connection's public certificate.
            when(appleConnectionQueryService.getAbmCertificate(organizationId, connectionId))
                    .thenReturn("abm-public-certificate\n");

            // Act and Assert: the file itself, as a PEM attachment.
            mockMvc.perform(get(PATH + "/" + connectionId + "/abm-certificate")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("application/x-pem-file"))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"ulak-apple-business-certificate.pem\""))
                    .andExpect(content().string("abm-public-certificate\n"));
        }

        @Test
        @DisplayName("The certificate of another organization's connection answers 404 APL_NOT_001")
        void connectionOfAnotherOrganization_answersNotFound() throws Exception {
            // Arrange: the service finds no such connection in the organization.
            when(appleConnectionQueryService.getAbmCertificate(organizationId, connectionId))
                    .thenThrow(new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND));

            // Act and Assert: 404 with the code.
            mockMvc.perform(get(PATH + "/" + connectionId + "/abm-certificate")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("APL_NOT_001"));
        }
    }

    @Nested
    @DisplayName("createApnsRequest")
    class CreateApnsRequest {

        @Test
        @DisplayName("The request is answered as a text file attachment")
        void request_isAnsweredAsTextAttachment() throws Exception {
            // Arrange: the service makes the request for the admin.
            when(appleConnectionService.createApnsRequest(user, organizationId, connectionId))
                    .thenReturn("signed-request");

            // Act and Assert: the base64 file itself, as an attachment.
            mockMvc.perform(post(PATH + "/" + connectionId + "/apns-request")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith("text/plain"))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"ulak-apns-request.txt\""))
                    .andExpect(content().string("signed-request"));
        }

        @Test
        @DisplayName("Without the vendor pair the request answers 409 APL_STA_003")
        void vendorNotConfigured_answersConflict() throws Exception {
            // Arrange
            when(appleConnectionService.createApnsRequest(user, organizationId, connectionId))
                    .thenThrow(new ConflictException(ExceptionDomainAppleError.STA_APPLE_MDM_VENDOR_NOT_CONFIGURED));

            // Act and Assert
            mockMvc.perform(post(PATH + "/" + connectionId + "/apns-request")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("APL_STA_003"));
        }
    }

    @Nested
    @DisplayName("uploadApnsCertificate")
    class UploadApnsCertificate {

        private final MockMultipartFile file = new MockMultipartFile("file", "push.pem", "application/x-pem-file",
                "push-certificate".getBytes(StandardCharsets.UTF_8));

        @Test
        @DisplayName("The file part is handed to the service and the connection is answered")
        void upload_answersConnection() throws Exception {
            // Arrange
            ArgumentCaptor<MultipartFile> uploaded =
                    ArgumentCaptor.forClass(MultipartFile.class);
            when(appleConnectionService.uploadApnsCertificate(eq(user), eq(organizationId), eq(connectionId),
                    uploaded.capture())).thenReturn(aResponse());

            // Act and Assert: 200 with the connection.
            mockMvc.perform(multipart(HttpMethod.PUT, PATH + "/" + connectionId + "/apns-certificate").file(file)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(connectionId.toString()));
            assertThat(uploaded.getValue().getBytes()).isEqualTo(file.getBytes());
        }

        @Test
        @DisplayName("A certificate of another topic answers 400 APL_API_006")
        void otherTopic_answersBadRequest() throws Exception {
            // Arrange
            when(appleConnectionService.uploadApnsCertificate(eq(user), eq(organizationId), eq(connectionId),
                    any())).thenThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_APNS_TOPIC_CHANGED));

            // Act and Assert
            mockMvc.perform(multipart(HttpMethod.PUT, PATH + "/" + connectionId + "/apns-certificate").file(file)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("APL_API_006"));
        }
    }

    @Nested
    @DisplayName("uploadAbmToken")
    class UploadAbmToken {

        private final MockMultipartFile file = new MockMultipartFile("file", "smime.p7m", "application/pkcs7-mime",
                "server-token".getBytes(StandardCharsets.UTF_8));

        @Test
        @DisplayName("The file part is handed to the service and the connection is answered")
        void upload_answersConnection() throws Exception {
            // Arrange: the service stores the token.
            ArgumentCaptor<MultipartFile> uploaded = ArgumentCaptor.forClass(MultipartFile.class);
            when(appleConnectionService.uploadAbmToken(eq(user), eq(organizationId), eq(connectionId),
                    uploaded.capture())).thenReturn(aResponse());

            // Act and Assert: 200 with the connection, the file as uploaded.
            mockMvc.perform(multipart(HttpMethod.PUT, PATH + "/" + connectionId + "/abm-token").file(file)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(connectionId.toString()));
            assertThat(uploaded.getValue().getBytes()).isEqualTo(file.getBytes());
        }

        @Test
        @DisplayName("A token that does not decrypt with the connection's key answers 400 APL_API_005")
        void unreadableToken_answersBadRequest() throws Exception {
            // Arrange: the service refuses the file.
            when(appleConnectionService.uploadAbmToken(eq(user), eq(organizationId), eq(connectionId), any()))
                    .thenThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_ABM_SERVER_TOKEN_UNREADABLE));

            // Act and Assert: 400 with the code.
            mockMvc.perform(multipart(HttpMethod.PUT, PATH + "/" + connectionId + "/abm-token").file(file)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("APL_API_005"));
        }

        @Test
        @DisplayName("A token Apple refuses answers 502 APL_UPS_002")
        void appleRefusal_answersBadGateway() throws Exception {
            // Arrange: Apple refuses the token.
            when(appleConnectionService.uploadAbmToken(eq(user), eq(organizationId), eq(connectionId), any()))
                    .thenThrow(new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_REFUSED));

            // Act and Assert: 502 with the code.
            mockMvc.perform(multipart(HttpMethod.PUT, PATH + "/" + connectionId + "/abm-token").file(file)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.error.code").value("APL_UPS_002"));
        }
    }
}
