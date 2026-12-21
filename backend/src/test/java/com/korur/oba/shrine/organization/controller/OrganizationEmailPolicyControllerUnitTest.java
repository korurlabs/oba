package com.korur.oba.shrine.organization.controller;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.constant.controller.OrganizationControllerResponseConstant;
import com.korur.oba.shrine.organization.dto.request.OrganizationEmailPolicyUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationEmailPolicyQueryService;
import com.korur.oba.shrine.organization.service.OrganizationEmailPolicyService;

@ExtendWith(MockitoExtension.class)
class OrganizationEmailPolicyControllerUnitTest {

    @Mock
    private OrganizationEmailPolicyService organizationEmailPolicyService;

    @Mock
    private OrganizationEmailPolicyQueryService organizationEmailPolicyQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private OrganizationEmailPolicyController controller;

    private OrganizationEmailPolicyResponse stubPolicy() {
        return new OrganizationEmailPolicyResponse(List.of("fepatex.nl", "korur.com"),
                OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);
    }

    @Nested
    @DisplayName("getEmailPolicy")
    class GetEmailPolicy {

        @Test
        @DisplayName("The read answers 200 with the policy in force")
        void policyExists_returnsOkWithPolicy() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            OrganizationEmailPolicyResponse policy = stubPolicy();
            when(organizationEmailPolicyQueryService.getPolicy(organizationId)).thenReturn(policy);

            // Act
            ResponseEntity<CustomResponse<OrganizationEmailPolicyResponse>> response =
                    controller.getEmailPolicy(organizationId);

            // Assert
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().success()).isTrue();
            assertThat(response.getBody().message())
                    .isEqualTo(OrganizationControllerResponseConstant.RESPONSE_EMAIL_POLICY_RETRIEVED);
            assertThat(response.getBody().data()).isEqualTo(policy);
        }

        @Test
        @DisplayName("Only an OWNER or ADMIN may read the policy")
        void handler_requiresAdminAccess() throws NoSuchMethodException {
            // Arrange
            Method handler = OrganizationEmailPolicyController.class.getDeclaredMethod("getEmailPolicy", UUID.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.ADMIN);
            assertThat(handler.isAnnotationPresent(GetMapping.class)).isTrue();
        }
    }

    @Nested
    @DisplayName("updateEmailPolicy")
    class UpdateEmailPolicy {

        @Test
        @DisplayName("The update hands the actor, organization and request to the service and answers 200 with the new policy")
        void validRequest_delegatesAndReturnsOk() {
            // Arrange
            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());
            UUID organizationId = UUID.randomUUID();
            OrganizationEmailPolicyUpdateRequest request = new OrganizationEmailPolicyUpdateRequest(
                    List.of("fepatex.nl", "korur.com"), OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);
            OrganizationEmailPolicyResponse policy = stubPolicy();
            when(organizationEmailPolicyService.updatePolicy(actor, organizationId, request)).thenReturn(policy);

            // Act
            ResponseEntity<CustomResponse<OrganizationEmailPolicyResponse>> response =
                    controller.updateEmailPolicy(actor, organizationId, request);

            // Assert
            verify(organizationEmailPolicyService).updatePolicy(actor, organizationId, request);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().message())
                    .isEqualTo(OrganizationControllerResponseConstant.RESPONSE_EMAIL_POLICY_UPDATED);
            assertThat(response.getBody().data()).isEqualTo(policy);
        }

        @Test
        @DisplayName("Only an OWNER or ADMIN may change the policy")
        void handler_requiresAdminAccess() throws NoSuchMethodException {
            // Arrange
            Method handler = OrganizationEmailPolicyController.class.getDeclaredMethod("updateEmailPolicy",
                    User.class, UUID.class, OrganizationEmailPolicyUpdateRequest.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.ADMIN);
            assertThat(handler.isAnnotationPresent(PutMapping.class)).isTrue();
        }
    }

    @Test
    @DisplayName("Both handlers live under the path organization")
    void controller_mapsToOrganizationEmailPolicyPath() {
        // Act
        RequestMapping mapping = OrganizationEmailPolicyController.class.getAnnotation(RequestMapping.class);

        // Assert
        assertThat(mapping.value()).containsExactly("/organizations/{organizationId}/email-policy");
    }
}
