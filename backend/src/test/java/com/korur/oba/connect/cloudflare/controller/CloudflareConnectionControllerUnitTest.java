package com.korur.oba.connect.cloudflare.controller;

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
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionCreateRequest;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionUpdateRequest;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.exception.ExceptionDomainCloudflareError;
import com.korur.oba.connect.cloudflare.fixture.CloudflareConnectionTestData;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * The Cloudflare connection endpoints, dispatched through a standalone MockMvc with the real exception
 * handler and bean validation, so the status codes and error codes are those the API serves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Cloudflare connection endpoints")
class CloudflareConnectionControllerUnitTest {

    private static final String PATH = "/cloudflare/connections";
    private static final String VALID_BODY = "{\"teamDomain\":\"" + CloudflareConnectionTestData.TEAM_DOMAIN
            + "\",\"audTag\":\"" + CloudflareConnectionTestData.AUD_TAG + "\"}";
    private static final String VALID_UPDATE_BODY = "{\"teamDomain\":\"" + CloudflareConnectionTestData.TEAM_DOMAIN
            + "\",\"audTag\":\"" + CloudflareConnectionTestData.AUD_TAG + "\",\"version\":3}";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private CloudflareConnectionService cloudflareConnectionService;

    @Mock
    private CloudflareConnectionQueryService cloudflareConnectionQueryService;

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
        mockMvc = MockMvcBuilders.standaloneSetup(new CloudflareConnectionController(cloudflareConnectionService,
                        cloudflareConnectionQueryService, loggingService))
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private CloudflareConnectionResponse aResponse() {
        return CloudflareConnectionResponse.builder()
                .id(connectionId)
                .teamDomain(CloudflareConnectionTestData.TEAM_DOMAIN)
                .audTag(CloudflareConnectionTestData.AUD_TAG)
                .version(3L)
                .createdAt(Instant.parse("2026-12-24T09:30:00Z"))
                .updatedAt(Instant.parse("2026-12-24T11:45:00Z"))
                .build();
    }

    private ResultMatcher[] everyFieldOf(String path) {
        return new ResultMatcher[] {
                jsonPath(path + ".id").value(connectionId.toString()),
                jsonPath(path + ".teamDomain").value(CloudflareConnectionTestData.TEAM_DOMAIN),
                jsonPath(path + ".audTag").value(CloudflareConnectionTestData.AUD_TAG),
                jsonPath(path + ".version").value(3),
                jsonPath(path + ".createdAt").value("2026-12-24T09:30:00Z"),
                jsonPath(path + ".updatedAt").value("2026-12-24T11:45:00Z")};
    }

    @Test
    @DisplayName("Every handler is restricted to organization admins")
    void everyHandler_isRestrictedToAdmins() {
        // Arrange: the handler methods of the controller.
        Method[] methods = CloudflareConnectionController.class.getDeclaredMethods();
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
        assertThat(handlers).isEqualTo(4);
    }

    @Nested
    @DisplayName("listConnections")
    class ListConnections {

        @Test
        @DisplayName("The organization's connection is listed")
        void connection_isListed() throws Exception {
            // Arrange: the organization has its connection.
            when(cloudflareConnectionQueryService.listConnections(organizationId)).thenReturn(List.of(aResponse()));

            // Act and Assert: 200 with the one connection.
            mockMvc.perform(get(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpectAll(everyFieldOf("$.data[0]"));
        }
    }

    @Nested
    @DisplayName("createConnection")
    class CreateConnection {

        @Test
        @DisplayName("A create answers 201 with the new connection")
        void create_answersCreated() throws Exception {
            // Arrange: the service creates the connection for the admin.
            when(cloudflareConnectionService.createConnection(eq(user), eq(organizationId),
                    any(CloudflareConnectionCreateRequest.class))).thenReturn(aResponse());

            // Act and Assert: 201 with the connection.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                    .andExpect(status().isCreated())
                    .andExpectAll(everyFieldOf("$.data"));
        }

        @Test
        @DisplayName("A second connection of the organization answers 409 CFL_STA_001")
        void secondConnection_answersConflict() throws Exception {
            // Arrange: the organization already has a connection.
            when(cloudflareConnectionService.createConnection(eq(user), eq(organizationId),
                    any(CloudflareConnectionCreateRequest.class)))
                    .thenThrow(new ConflictException(ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_EXISTS));

            // Act and Assert: 409 with the code.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("CFL_STA_001"));
        }

        @Test
        @DisplayName("A team domain outside cloudflareaccess.com answers 422 and reaches no service")
        void foreignTeamDomain_answersUnprocessable() throws Exception {
            // Arrange: a team domain on another domain.
            String body = "{\"teamDomain\":\"korur.example.com\",\"audTag\":\""
                    + CloudflareConnectionTestData.AUD_TAG + "\"}";

            // Act and Assert: 422.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnprocessableEntity());
            // Assert: nothing was created.
            verifyNoInteractions(cloudflareConnectionService);
        }

        @Test
        @DisplayName("An AUD tag that is not 64 lower-case hex answers 422 and reaches no service")
        void malformedAudTag_answersUnprocessable() throws Exception {
            // Arrange: an upper-case, short tag.
            String body = "{\"teamDomain\":\"" + CloudflareConnectionTestData.TEAM_DOMAIN + "\",\"audTag\":\"ABC123\"}";

            // Act and Assert: 422.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnprocessableEntity());
            // Assert: nothing was created.
            verifyNoInteractions(cloudflareConnectionService);
        }
    }

    @Nested
    @DisplayName("updateConnection")
    class UpdateConnection {

        @Test
        @DisplayName("An update answers 200 with the changed connection")
        void update_answersOk() throws Exception {
            // Arrange: the service changes the connection.
            when(cloudflareConnectionService.updateConnection(eq(user), eq(organizationId), eq(connectionId),
                    any(CloudflareConnectionUpdateRequest.class))).thenReturn(aResponse());

            // Act and Assert: 200 with the connection.
            mockMvc.perform(put(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE_BODY))
                    .andExpect(status().isOk())
                    .andExpectAll(everyFieldOf("$.data"));
        }

        @Test
        @DisplayName("An outdated version answers 409 CFL_STA_003")
        void outdatedVersion_answersConflict() throws Exception {
            // Arrange: someone saved the connection since.
            when(cloudflareConnectionService.updateConnection(eq(user), eq(organizationId), eq(connectionId),
                    any(CloudflareConnectionUpdateRequest.class))).thenThrow(new ConflictException(
                    ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_VERSION_OUTDATED));

            // Act and Assert: 409 with the code.
            mockMvc.perform(put(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE_BODY))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("CFL_STA_003"));
        }

        @Test
        @DisplayName("A team domain outside cloudflareaccess.com answers 422 and reaches no service")
        void foreignTeamDomain_answersUnprocessable() throws Exception {
            // Arrange: a team domain on another domain.
            String body = "{\"teamDomain\":\"korur.example.com\",\"audTag\":\""
                    + CloudflareConnectionTestData.AUD_TAG + "\",\"version\":3}";

            // Act and Assert: 422.
            mockMvc.perform(put(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnprocessableEntity());
            // Assert: nothing was changed.
            verifyNoInteractions(cloudflareConnectionService);
        }

        @Test
        @DisplayName("An AUD tag that is not 64 lower-case hex answers 422 and reaches no service")
        void malformedAudTag_answersUnprocessable() throws Exception {
            // Arrange: an upper-case, short tag.
            String body = "{\"teamDomain\":\"" + CloudflareConnectionTestData.TEAM_DOMAIN
                    + "\",\"audTag\":\"ABC123\",\"version\":3}";

            // Act and Assert: 422.
            mockMvc.perform(put(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnprocessableEntity());
            // Assert: nothing was changed.
            verifyNoInteractions(cloudflareConnectionService);
        }

        @Test
        @DisplayName("A missing version answers 422, so no change skips the check against the stored connection")
        void missingVersion_answersUnprocessable() throws Exception {
            // Arrange: a body without the version it is based on.
            String body = VALID_BODY;

            // Act and Assert: 422.
            mockMvc.perform(put(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnprocessableEntity());
            // Assert: nothing was changed.
            verifyNoInteractions(cloudflareConnectionService);
        }
    }

    @Nested
    @DisplayName("deleteConnection")
    class DeleteConnection {

        @Test
        @DisplayName("A delete answers 200")
        void delete_answersOk() throws Exception {
            // Act and Assert: 200.
            mockMvc.perform(delete(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID,
                            organizationId))
                    .andExpect(status().isOk());
            // Assert: the service deleted it for the admin.
            verify(cloudflareConnectionService).deleteConnection(user, organizationId, connectionId);
        }

        @Test
        @DisplayName("A connection of another organization answers 404 CFL_NOT_001")
        void connectionOfAnotherOrganization_answersNotFound() throws Exception {
            // Arrange: the organization has no such connection.
            doThrow(new NotFoundException(
                            ExceptionDomainCloudflareError.NOT_CLOUDFLARE_CONNECTION_FOUND))
                    .when(cloudflareConnectionService).deleteConnection(user, organizationId, connectionId);

            // Act and Assert: 404 with the code.
            mockMvc.perform(delete(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID,
                            organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("CFL_NOT_001"));
        }
    }
}
