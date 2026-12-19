package com.korur.oba.apps.otak.outreach.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.controller.OutreachTestSendControllerResponseConstant;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendConversionRequest;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendRequest;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.service.OutreachTestSendQueryService;
import com.korur.oba.apps.otak.outreach.service.OutreachTestSendService;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

@ExtendWith(MockitoExtension.class)
class OutreachTestSendControllerUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID outreachId = UUID.randomUUID();

    @Mock
    private OutreachTestSendService outreachTestSendService;

    @Mock
    private OutreachTestSendQueryService outreachTestSendQueryService;

    private OutreachTestSendController controller;

    @BeforeEach
    void setUp() {
        controller = new OutreachTestSendController(outreachTestSendService, outreachTestSendQueryService,
                new LoggingService());
    }

    @Test
    @DisplayName("The test sends and the conversion live under the outreach they belong to")
    void controller_servesTheNestedPaths() throws NoSuchMethodException {
        // Act
        String[] paths = OutreachTestSendController.class.getAnnotation(RequestMapping.class).value();
        String[] sendPaths = OutreachTestSendController.class.getMethod("sendOutreachTest", UUID.class, User.class,
                UUID.class, OutreachTestSendRequest.class).getAnnotation(PostMapping.class).value();
        String[] listPaths = OutreachTestSendController.class.getMethod("listOutreachTests", UUID.class, UUID.class)
                .getAnnotation(GetMapping.class).value();
        String[] conversionPaths = OutreachTestSendController.class.getMethod("convertOutreachToTestSend",
                UUID.class, User.class, UUID.class, OutreachTestSendConversionRequest.class)
                .getAnnotation(PostMapping.class).value();

        // Assert
        assertThat(paths).containsExactly("/otak/outreaches/{outreachId}");
        assertThat(sendPaths).containsExactly("/test-sends");
        assertThat(listPaths).containsExactly("/test-sends");
        assertThat(conversionPaths).containsExactly("/test-send-conversion");
    }

    @Nested
    @DisplayName("Sending a test of an outreach")
    class SendOutreachTest {

        @Test
        @DisplayName("Only admins and owners may send a test, because it goes out from a company mailbox")
        void handler_requiresAdmin() throws NoSuchMethodException {
            // Arrange
            Method handler = OutreachTestSendController.class.getMethod("sendOutreachTest", UUID.class, User.class,
                    UUID.class, OutreachTestSendRequest.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.ADMIN);
        }

        @Test
        @DisplayName("The test is sent for the header's organization and the record answered with 201")
        void validRequest_delegatesAndReturns201() {
            // Arrange
            User user = User.builder().build();
            OutreachTestSendRequest request = new OutreachTestSendRequest(UUID.randomUUID(), "merthan@korur.example");
            OutreachTestSendResponse testSend = OutreachTestSendResponse.builder().id(UUID.randomUUID())
                    .outreachId(outreachId).build();
            when(outreachTestSendService.send(organizationId, user, outreachId, request)).thenReturn(testSend);

            // Act
            ResponseEntity<CustomResponse<OutreachTestSendResponse>> response =
                    controller.sendOutreachTest(organizationId, user, outreachId, request);

            // Assert
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(response.getBody().message())
                    .isEqualTo(OutreachTestSendControllerResponseConstant.RESPONSE_OUTREACH_TEST_SENT);
            assertThat(response.getBody().data()).isSameAs(testSend);
        }
    }

    @Nested
    @DisplayName("Converting an outreach into a test send")
    class ConvertOutreachToTestSend {

        @Test
        @DisplayName("Only admins and owners may convert, because the conversion deletes the outreach")
        void handler_requiresAdmin() throws NoSuchMethodException {
            // Arrange
            Method handler = OutreachTestSendController.class.getMethod("convertOutreachToTestSend", UUID.class,
                    User.class, UUID.class, OutreachTestSendConversionRequest.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.ADMIN);
        }

        @Test
        @DisplayName("The outreach is converted for the header's organization and the test send answered with 201")
        void validRequest_delegatesAndReturns201() {
            // Arrange
            User user = User.builder().build();
            OutreachTestSendConversionRequest request = new OutreachTestSendConversionRequest(UUID.randomUUID());
            OutreachTestSendResponse testSend = OutreachTestSendResponse.builder().id(UUID.randomUUID())
                    .outreachId(request.targetOutreachId()).build();
            when(outreachTestSendService.convert(organizationId, user, outreachId, request)).thenReturn(testSend);

            // Act
            ResponseEntity<CustomResponse<OutreachTestSendResponse>> response =
                    controller.convertOutreachToTestSend(organizationId, user, outreachId, request);

            // Assert
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(response.getBody().message())
                    .isEqualTo(OutreachTestSendControllerResponseConstant.RESPONSE_OUTREACH_CONVERTED_TO_TEST_SEND);
            assertThat(response.getBody().data()).isSameAs(testSend);
        }
    }

    @Nested
    @DisplayName("Listing the test sends of an outreach")
    class ListOutreachTests {

        @Test
        @DisplayName("Every member may read the test sends; a guest may not")
        void handler_requiresMember() throws NoSuchMethodException {
            // Arrange
            Method handler = OutreachTestSendController.class.getMethod("listOutreachTests", UUID.class, UUID.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.MEMBER);
        }

        @Test
        @DisplayName("The list is read for the header's organization and answered unpaged with 200")
        void outreachOfTheOrganization_delegatesAndReturns200() {
            // Arrange
            OutreachTestSendResponse testSend = OutreachTestSendResponse.builder().id(UUID.randomUUID())
                    .outreachId(outreachId).build();
            List<OutreachTestSendResponse> testSends = List.of(testSend);
            when(outreachTestSendQueryService.list(organizationId, outreachId)).thenReturn(testSends);

            // Act
            ResponseEntity<CustomResponse<List<OutreachTestSendResponse>>> response =
                    controller.listOutreachTests(organizationId, outreachId);

            // Assert
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().message())
                    .isEqualTo(OutreachTestSendControllerResponseConstant.RESPONSE_OUTREACH_TEST_LIST_RETRIEVED);
            assertThat(response.getBody().data()).isSameAs(testSends);
            assertThat(response.getBody().pagination()).isNull();
        }
    }
}
