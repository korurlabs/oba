package com.korur.oba.shrine.organization.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.dto.request.OrganizationUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationEmailDomain;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;

class OrganizationMapperEmailPolicyUnitTest {

    private OrganizationMapper organizationMapper;

    @BeforeEach
    void setUp() {
        organizationMapper = new OrganizationMapper();
    }

    private Organization stubOrganization(OrganizationGuestEmailPolicy policy, List<OrganizationEmailDomain> domains) {
        return Organization.builder()
                .name("Acme")
                .status(OrganizationStatus.ACTIVE)
                .guestEmailPolicy(policy)
                .emailDomains(new ArrayList<>(domains))
                .build();
    }

    private OrganizationEmailDomain stubDomain(String domain) {
        return OrganizationEmailDomain.builder()
                .organizationId(UUID.randomUUID())
                .domain(domain)
                .build();
    }

    @Nested
    @DisplayName("toEmailPolicyResponse")
    class ToEmailPolicyResponse {

        @Test
        @DisplayName("The response lists the organization's domain names alphabetically and carries the guest policy")
        void domainsOutOfOrder_listsThemAlphabeticallyWithGuestPolicy() {
            // Arrange
            Organization organization = stubOrganization(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS,
                    List.of(stubDomain("korur.com"), stubDomain("fepatex.nl")));

            // Act
            OrganizationEmailPolicyResponse response = organizationMapper.toEmailPolicyResponse(organization);

            // Assert
            assertThat(response.allowedDomains()).containsExactly("fepatex.nl", "korur.com");
            assertThat(response.guestPolicy()).isEqualTo(OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);
        }

        @Test
        @DisplayName("An organization without domains answers an empty list, meaning every domain is allowed")
        void noDomains_returnsEmptyList() {
            // Arrange
            Organization organization = stubOrganization(OrganizationGuestEmailPolicy.ANY_DOMAIN, List.of());

            // Act
            OrganizationEmailPolicyResponse response = organizationMapper.toEmailPolicyResponse(organization);

            // Assert
            assertThat(response.allowedDomains()).isEmpty();
            assertThat(response.guestPolicy()).isEqualTo(OrganizationGuestEmailPolicy.ANY_DOMAIN);
        }

        @Test
        @DisplayName("A new organization defaults to ANY_DOMAIN, so nothing is restricted until an admin decides")
        void organizationBuiltWithoutPolicy_defaultsToAnyDomain() {
            // Arrange
            Organization organization = Organization.builder().name("Acme").status(OrganizationStatus.ACTIVE).build();

            // Act
            OrganizationEmailPolicyResponse response = organizationMapper.toEmailPolicyResponse(organization);

            // Assert
            assertThat(response.guestPolicy()).isEqualTo(OrganizationGuestEmailPolicy.ANY_DOMAIN);
        }
    }

    @Nested
    @DisplayName("updateEntity")
    class UpdateEntity {

        @Test
        @DisplayName("The general organization update never changes the guest policy or the allowed domains")
        void generalUpdate_leavesGuestPolicyAndDomainsUntouched() {
            // Arrange
            Organization organization = stubOrganization(OrganizationGuestEmailPolicy.NO_GUESTS,
                    List.of(stubDomain("korur.com")));
            OrganizationUpdateRequest request = new OrganizationUpdateRequest("Renamed", null, null, null, null, null);

            // Act
            organizationMapper.updateEntity(organization, request);

            // Assert
            assertThat(organization.getName()).isEqualTo("Renamed");
            assertThat(organization.getGuestEmailPolicy()).isEqualTo(OrganizationGuestEmailPolicy.NO_GUESTS);
            assertThat(organization.getEmailDomains()).hasSize(1);
            assertThat(organization.getEmailDomains().get(0).getDomain()).isEqualTo("korur.com");
        }
    }
}
