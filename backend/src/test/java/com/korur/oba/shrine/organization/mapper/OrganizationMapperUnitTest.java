package com.korur.oba.shrine.organization.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.dto.request.OrganizationUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationDetailResponse;
import com.korur.oba.shrine.organization.dto.response.OrganizationListResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;

class OrganizationMapperUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.fromString("5b0e7c1a-3f7d-4a52-9a43-0f2a1c9d8e11");
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-01T09:30:00Z");

    private OrganizationMapper organizationMapper;

    @BeforeEach
    void setUp() {
        organizationMapper = new OrganizationMapper();
    }

    private Organization stubOrganization() {
        return Organization.builder()
                .id(ORGANIZATION_ID)
                .createdAt(CREATED_AT)
                .updatedAt(UPDATED_AT)
                .name("Acme")
                .description("A description")
                .industry("Finance")
                .companySize("50-100")
                .country("DEU")
                .website("https://acme.io")
                .status(OrganizationStatus.ACTIVE)
                .build();
    }

    @Nested
    @DisplayName("updateEntity")
    class UpdateEntity {

        @Test
        @DisplayName("Every field of the request is written onto the organization")
        void allFieldsProvided_writesEveryField() {
            // Arrange
            Organization organization = stubOrganization();
            OrganizationUpdateRequest request = new OrganizationUpdateRequest(
                    "Updated Acme", "New description", "Technology", "11-50", "NLD", "https://updated.io");

            // Act
            organizationMapper.updateEntity(organization, request);

            // Assert
            assertEquals("Updated Acme", organization.getName());
            assertEquals("New description", organization.getDescription());
            assertEquals("Technology", organization.getIndustry());
            assertEquals("11-50", organization.getCompanySize());
            assertEquals("NLD", organization.getCountry());
            assertEquals("https://updated.io", organization.getWebsite());
        }

        @Test
        @DisplayName("An optional field sent empty clears the stored value")
        void nullOptionalFields_clearsFieldsToNull() {
            // Arrange
            Organization organization = stubOrganization();
            OrganizationUpdateRequest request = new OrganizationUpdateRequest("Acme", null, null, null, null, null);

            // Act
            organizationMapper.updateEntity(organization, request);

            // Assert
            assertEquals("Acme", organization.getName());
            assertNull(organization.getDescription());
            assertNull(organization.getIndustry());
            assertNull(organization.getCompanySize());
            assertNull(organization.getCountry());
            assertNull(organization.getWebsite());
        }

        @Test
        @DisplayName("Sent values are written and empty optional fields are cleared in one update")
        void mixedFields_writesProvidedAndClearsNull() {
            // Arrange
            Organization organization = stubOrganization();
            OrganizationUpdateRequest request = new OrganizationUpdateRequest(
                    "Updated Acme", null, "Technology", null, "NLD", null);

            // Act
            organizationMapper.updateEntity(organization, request);

            // Assert
            assertEquals("Updated Acme", organization.getName());
            assertNull(organization.getDescription());
            assertEquals("Technology", organization.getIndustry());
            assertNull(organization.getCompanySize());
            assertEquals("NLD", organization.getCountry());
            assertNull(organization.getWebsite());
        }

        @Test
        @DisplayName("The general update never changes the organization's status")
        void anyRequest_leavesStatusUntouched() {
            // Arrange
            Organization organization = stubOrganization();
            OrganizationUpdateRequest request = new OrganizationUpdateRequest("Acme", null, null, null, null, null);

            // Act
            organizationMapper.updateEntity(organization, request);

            // Assert
            assertEquals(OrganizationStatus.ACTIVE, organization.getStatus());
        }
    }

    @Nested
    @DisplayName("toListResponse")
    class ToListResponse {

        @Test
        @DisplayName("A list row carries the organization's id, creation time, name and status")
        void organization_copiesEveryListField() {
            // Arrange
            Organization organization = stubOrganization();

            // Act
            OrganizationListResponse response = organizationMapper.toListResponse(organization);

            // Assert
            assertEquals(ORGANIZATION_ID, response.id());
            assertEquals(CREATED_AT, response.createdAt());
            assertEquals("Acme", response.name());
            assertEquals(OrganizationStatus.ACTIVE, response.status());
        }
    }

    @Nested
    @DisplayName("toDetailResponse")
    class ToDetailResponse {

        @Test
        @DisplayName("The organization page carries every detail of the organization")
        void organization_copiesEveryDetailField() {
            // Arrange
            Organization organization = stubOrganization();

            // Act
            OrganizationDetailResponse response = organizationMapper.toDetailResponse(organization);

            // Assert
            assertEquals(ORGANIZATION_ID, response.id());
            assertEquals(CREATED_AT, response.createdAt());
            assertEquals(UPDATED_AT, response.updatedAt());
            assertEquals("Acme", response.name());
            assertEquals("A description", response.description());
            assertEquals("Finance", response.industry());
            assertEquals("50-100", response.companySize());
            assertEquals("DEU", response.country());
            assertEquals("https://acme.io", response.website());
            assertEquals(OrganizationStatus.ACTIVE, response.status());
        }

        @Test
        @DisplayName("An organization without optional details shows them as null")
        void organizationWithoutOptionalDetails_showsNull() {
            // Arrange
            Organization organization = Organization.builder()
                    .id(ORGANIZATION_ID)
                    .name("Acme")
                    .status(OrganizationStatus.ACTIVE)
                    .build();

            // Act
            OrganizationDetailResponse response = organizationMapper.toDetailResponse(organization);

            // Assert
            assertNull(response.description());
            assertNull(response.industry());
            assertNull(response.companySize());
            assertNull(response.country());
            assertNull(response.website());
        }
    }
}
