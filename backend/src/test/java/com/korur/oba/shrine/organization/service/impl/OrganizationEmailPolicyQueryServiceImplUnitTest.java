package com.korur.oba.shrine.organization.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationEmailDomain;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;
import com.korur.oba.shrine.organization.mapper.OrganizationMapper;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

@ExtendWith(MockitoExtension.class)
class OrganizationEmailPolicyQueryServiceImplUnitTest {

    @Mock
    private OrganizationValidator organizationValidator;

    // The real mapper, so the answer proves the domains are read from the organization.
    @Spy
    private OrganizationMapper organizationMapper = new OrganizationMapper();

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private OrganizationEmailPolicyQueryServiceImpl service;

    @Nested
    @DisplayName("getPolicy")
    class GetPolicy {

        @Test
        @DisplayName("The policy is built from the organization's guest policy and its own domains, alphabetical")
        void organizationWithDomains_returnsMappedPolicy() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            Organization organization = Organization.builder()
                    .name("Acme")
                    .guestEmailPolicy(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS)
                    .build();
            organization.getEmailDomains().addAll(List.of(
                    OrganizationEmailDomain.builder().organizationId(organizationId).domain("korur.com").build(),
                    OrganizationEmailDomain.builder().organizationId(organizationId).domain("fepatex.nl").build()));
            when(organizationValidator.ensureOrganizationExists(organizationId)).thenReturn(organization);

            // Act
            OrganizationEmailPolicyResponse actual = service.getPolicy(organizationId);

            // Assert
            assertThat(actual.allowedDomains()).containsExactly("fepatex.nl", "korur.com");
            assertThat(actual.guestPolicy()).isEqualTo(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);
        }

        @Test
        @DisplayName("An unknown organization is refused before any policy is built")
        void organizationMissing_throwsAndBuildsNoPolicy() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            when(organizationValidator.ensureOrganizationExists(organizationId))
                    .thenThrow(new NotFoundException());

            // Act and Assert
            assertThatThrownBy(() -> service.getPolicy(organizationId)).isInstanceOf(NotFoundException.class);
            verifyNoInteractions(organizationMapper);
        }
    }
}
